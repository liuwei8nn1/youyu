import axios, { type AxiosInstance, type AxiosRequestConfig, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { useUserStore } from '@/stores/user'
import type { ApiResponse } from '@/types'
import {
  buildSignatureHeaders,
  contentDigest,
  paramDigest,
  serializeRequestBody,
  stringifyParams,
  getAppSecret,
  syncServerTime
} from './sign'
import { decryptData } from './decrypt'

const BASE_URL = '/api'

// 主客户端：登录态 + 签名
const service: AxiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 15000
})

// 刷新 Token 专用客户端：只签名，不挂响应拦截器，避免 401 递归刷新
const authClient: AxiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 15000
})

let refreshPromise: Promise<string> | null = null

// 网关：access token 过期返回 HTTP 200 + 该码（预期内的会话续期，不应视为错误）
const ACCESS_TOKEN_EXPIRED = '401002'
// 网关：员工未改初始密码返回 HTTP 200 + 该码（预期状态，前端跳改密页）
const MUST_CHANGE_PASSWORD = '403003'
// 码表未授权（防御性兜底：正常由网关直接返回 HTTP 401）
const UNAUTHORIZED = '401001'

const getAccessToken = (): string | null => localStorage.getItem('accessToken')

const saveTokens = (accessToken: string): void => {
  localStorage.setItem('accessToken', accessToken)
}

const clearTokens = (): void => {
  localStorage.removeItem('accessToken')
  // 兼容旧版本遗留的 refreshToken，新版 Web 端不再落盘
  localStorage.removeItem('refreshToken')
}

// 旧版本把 refreshToken 存在 localStorage，新版改为 HttpOnly Cookie，启动时清掉残留
localStorage.removeItem('refreshToken')

/**
 * 把 params 固化成 URL 查询串，并返回网关看到的完整路径。
 * 签名和实际发送必须用同一份查询串，否则排序/编码差异会让验签失败。
 */
function resolveRequestPath(config: InternalAxiosRequestConfig): string {
  let relativeUrl = config.url ?? ''
  const params = config.params
  if (params) {
    const query = params instanceof URLSearchParams
      ? params.toString()
      : stringifyParams(params as Record<string, unknown>)
    if (query) {
      relativeUrl += (relativeUrl.includes('?') ? '&' : '?') + query
    }
    config.params = undefined
  }
  config.url = relativeUrl

  const base = config.baseURL ?? ''
  if (/^https?:\/\//i.test(relativeUrl)) {
    const url = new URL(relativeUrl)
    return url.pathname + url.search
  }
  if (/^https?:\/\//i.test(base)) {
    const url = new URL(base.replace(/\/+$/, '') + '/' + relativeUrl.replace(/^\/+/, ''))
    return url.pathname + url.search
  }
  return base.replace(/\/+$/, '') + '/' + relativeUrl.replace(/^\/+/, '')
}

/**
 * 请求签名：先序列化 body，再按网关规则拼串做 HMAC-SHA256。
 * body 只序列化一次，确保摘要与真正发出的字节/参数完全一致。
 * - JSON：YY-Digest = sha-256(raw bytes)
 * - form-urlencoded：YY-Digest = sha-256-form(query + body 规范化参数串)
 * - multipart / 无 body：不带摘要
 */
async function signRequest(config: InternalAxiosRequestConfig): Promise<InternalAxiosRequestConfig> {
  const serialized = serializeRequestBody(config.data)
  if (serialized.body !== undefined) {
    config.data = serialized.body
    if (serialized.isJson) {
      config.headers.set('Content-Type', 'application/json')
    }
  }

  const path = resolveRequestPath(config)

  const contentType = String(config.headers.get('Content-Type') ?? '').toLowerCase()
  const isForm = serialized.isForm
    || (typeof serialized.body === 'string' && contentType.includes('application/x-www-form-urlencoded'))
  if (isForm && !contentType) {
    config.headers.set('Content-Type', 'application/x-www-form-urlencoded')
  }

  let digest = ''
  if (serialized.bodyBytes && serialized.bodyBytes.length > 0) {
    if (isForm && typeof serialized.body === 'string') {
      digest = await paramDigest(path, serialized.body)
    } else {
      digest = await contentDigest(serialized.bodyBytes)
    }
  }

  const headers = await buildSignatureHeaders(
    config.method ?? 'GET',
    path,
    digest
  )
  Object.entries(headers).forEach(([name, value]) => config.headers.set(name, value))
  return config
}

// 主客户端：先加登录态，再签名（注册顺序即执行顺序）
service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getAccessToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

service.interceptors.request.use(signRequest)
authClient.interceptors.request.use(signRequest)

const refreshTokenFn = async (): Promise<string> => {
  // 必须走签名客户端：开启网关验签后，裸 axios 的刷新请求会被拒绝
  // Web 端 refreshToken 存在 HttpOnly Cookie 里，浏览器自动携带（同源 /api），前端不传也不落盘
  const response = await authClient.post<ApiResponse<{ accessToken: string }>>(
    '/auth/sso/refresh'
  )
  if (response.data.code === '200' && response.data.data?.accessToken) {
    const { accessToken } = response.data.data
    saveTokens(accessToken)
    useUserStore().token = accessToken
    return accessToken
  }
  throw new Error(response.data.message || 'Token refresh failed')
}

function invalidateSession(): void {
  useUserStore().resetUserState()
  if (router.currentRoute.value.path !== '/login') {
    router.push('/login')
  }
}

type RetryableRequest = InternalAxiosRequestConfig & { _retry?: boolean; _signRetry?: boolean }

/**
 * 安全解析 JSON 文本。
 * 错误响应体可能为空、被代理改写或不是 JSON，这里解析失败返回 null，交给调用方走默认提示。
 */
function parseJsonBody(text: string): ApiResponse | null {
  if (!text) {
    return null
  }
  try {
    return JSON.parse(text) as ApiResponse
  } catch {
    return null
  }
}

/**
 * 用 refresh token 续期后重放原请求。
 * 并发请求共用同一个 refreshPromise，只刷新一次；重放只做一次，避免循环。
 */
async function refreshAndRetry(originalRequest: RetryableRequest): Promise<any> {
  const currentToken = getAccessToken()
  if (originalRequest._retry || !currentToken) {
    invalidateSession()
    throw new Error('登录已过期')
  }
  originalRequest._retry = true
  // 迟到的过期响应可能仍属于旧 token，直接用已续期的 token 重试
  if (originalRequest.headers.get('Authorization') !== `Bearer ${currentToken}`) {
    return service(originalRequest)
  }
  if (!refreshPromise) {
    refreshPromise = refreshTokenFn().catch((refreshError) => {
      invalidateSession()
      ElMessage.error('登录已过期，请重新登录')
      throw refreshError
    }).finally(() => {
      refreshPromise = null
    })
  }
  await refreshPromise
  return service(originalRequest)
}

service.interceptors.response.use(
  async (response: AxiosResponse): Promise<any> => {
    // 顺手用响应头校正时钟偏差（本机时间不准会让 YY-Timestamp 落在网关窗口外）
    syncServerTime(response.headers as unknown as Record<string, unknown>)
    // 二进制下载（导出/附件）：文件流没有统一 Result 包装
    if (response.config.responseType === 'blob') {
      // 网关在 token 过期时会按 JSON 返回 200 + 401002；此时先续期再重放，
      // 其余 JSON 错误体交给 downloadFile 按 Content-Type 统一提示
      const contentType = String(response.headers['content-type'] || '')
      if (contentType.includes('application/json')) {
        const body = parseJsonBody(await (response.data as Blob).text())
        if (body?.code === ACCESS_TOKEN_EXPIRED) {
          return refreshAndRetry(response.config as RetryableRequest)
        }
      }
      return response
    }
    const res = response.data as ApiResponse
    // 业务码非 "200" 一律 reject，页面内不需要再判断 code
    if (res.code !== '200') {
      // access token 过期是正常续期：静默刷新并重放，不弹提示
      if (res.code === ACCESS_TOKEN_EXPIRED) {
        return refreshAndRetry(response.config as RetryableRequest)
      }
      // 初始密码未改：网关只放行改密相关接口，其余请求返回 200 + 403003。
      // 这里直接把人送到改密页，而不是弹一个「权限不足」让用户无从下手。
      if (res.code === MUST_CHANGE_PASSWORD) {
        ElMessage.warning(res.message || '请先修改初始密码')
        if (router.currentRoute.value.path !== '/change-password') {
          router.push({ path: '/change-password', query: { forced: '1' } })
        }
        return Promise.reject(new Error(res.message || '请先修改初始密码'))
      }
      ElMessage.error(res.message || 'Error')
      if (res.code === UNAUTHORIZED) {
        invalidateSession()
      }
      return Promise.reject(new Error(res.message || 'Error'))
    }
    // 加密响应：后端设置 YY-Encrypted: 1 头，data 为密文，解密后还原为对象
    if (response.headers['yy-encrypted'] === '1' && typeof res.data === 'string') {
      try {
        const plainJson = await decryptData(res.data, getAppSecret())
        res.data = JSON.parse(plainJson)
      } catch (e) {
        ElMessage.error('响应数据解密失败')
        return Promise.reject(new Error('响应数据解密失败'))
      }
    }
    return res
  },
  async (error) => {
    const originalRequest = error.config as RetryableRequest | undefined
    const status = error.response?.status

    // 网关验签失败已统一走码表（401001 / 400），不再返回旧字符串 SIGN_ERROR。
    // 时钟偏差是最常见的成因：先用本次响应的 X-Server-Time 校正，偏差确实变了才重签重试一次；
    // 正常未登录 / 令牌无效的 401 偏差约为 0，不会重试，继续走下面的刷新 Token 分支。
    if ((status === 400 || status === 401) && originalRequest && !originalRequest._signRetry) {
      const adjusted = syncServerTime(
        error.response?.headers as unknown as Record<string, unknown> | undefined
      )
      if (adjusted) {
        originalRequest._signRetry = true
        return service(originalRequest)
      }
    }

    if (status === 401 && originalRequest) {
      return refreshAndRetry(originalRequest)
    }
    // 4xx/5xx 现在是真实 HTTP 状态，后端文案在 body 的 message 里；
    // 直接弹 error.message 会给用户看 "Request failed with status code 403"
    const errorData = error.response?.data
    let bizMessage = (errorData as ApiResponse | undefined)?.message
    // responseType=blob 时，Axios 将非 2xx 的 JSON 错误体也作为 Blob 放在 error.response.data。
    // 异常协议改为真实 4xx/5xx 后，下载接口常走这里；先解出 message，避免只显示 Axios 状态文案。
    if (errorData instanceof Blob && String(error.response?.headers?.['content-type'] || '').includes('application/json')) {
      bizMessage = parseJsonBody(await errorData.text())?.message
    }
    ElMessage.error(bizMessage || error.message || 'Network Error')
    return Promise.reject(error)
  }
)

// 包装 request 函数，提供类型支持
function request<T = any>(config: AxiosRequestConfig): Promise<ApiResponse<T>> {
  return service(config) as Promise<ApiResponse<T>>
}

/**
 * 从 Content-Disposition 解析文件名，优先 RFC 5987 的 {@code filename*=UTF-8''}
 */
function parseDownloadFilename(disposition?: string): string | null {
  if (!disposition) return null
  const utf8Match = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8Match) return decodeURIComponent(utf8Match[1].trim())
  const plainMatch = /filename="?([^";]+)"?/i.exec(disposition)
  return plainMatch ? decodeURIComponent(plainMatch[1].trim()) : null
}

/**
 * 下载二进制文件（导出、附件）
 * <p>
 * 复用同一个签名客户端，登录态、网关验签、401 刷新与普通请求一致；
 * 响应不经 JSON 解析直接取 Blob。
 * <p>
 * 后端在写流之前失败时（如导出超上限、无权限）仍返回 JSON 错误体，
 * 这里按 Content-Type 识别后抛业务错误，避免把错误响应当文件存下来。
 */
export async function downloadFile(config: AxiosRequestConfig, fallbackName: string): Promise<void> {
  const response = await service({ ...config, responseType: 'blob' })
  const blob = response.data as Blob

  const contentType = String(response.headers['content-type'] ?? '')
  if (contentType.includes('application/json')) {
    const res = parseJsonBody(await blob.text())
    const message = res?.message || '下载失败'
    ElMessage.error(message)
    throw new Error(message)
  }

  const filename = parseDownloadFilename(response.headers['content-disposition']) || fallbackName
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

export default request
export { saveTokens, clearTokens, getAccessToken }
