import axios, { type AxiosInstance, type AxiosRequestConfig, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import type { ApiResponse } from '@/types'
import {
  buildSignatureHeaders,
  contentDigest,
  paramDigest,
  serializeRequestBody,
  stringifyParams,
  getAppSecret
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

// 是否正在刷新 token
let isRefreshing = false
let requests: Array<(token: string) => void> = []

const getAccessToken = (): string | null => localStorage.getItem('accessToken')
const getRefreshToken = (): string | null => localStorage.getItem('refreshToken')

const saveTokens = (accessToken: string, refreshToken?: string): void => {
  localStorage.setItem('accessToken', accessToken)
  if (refreshToken) localStorage.setItem('refreshToken', refreshToken)
}

const clearTokens = (): void => {
  localStorage.removeItem('accessToken')
  localStorage.removeItem('refreshToken')
}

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
  const refreshTokenValue = getRefreshToken()
  if (!refreshTokenValue) throw new Error('No refresh token')
  try {
    // 必须走签名客户端：开启网关验签后，裸 axios 的刷新请求会被拒绝
    const response = await authClient.post<ApiResponse<{ accessToken: string; refreshToken?: string }>>(
      '/auth/sso/refresh',
      null,
      { params: { refreshToken: refreshTokenValue } }
    )
    if (response.data.code === '200' && response.data.data) {
      const { accessToken, refreshToken: newRefreshToken } = response.data.data
      saveTokens(accessToken, newRefreshToken || refreshTokenValue)
      return accessToken
    }
    throw new Error(response.data.message || 'Token refresh failed')
  } catch (error) {
    clearTokens()
    router.push('/login')
    throw error
  }
}

service.interceptors.response.use(
  async (response: AxiosResponse): Promise<any> => {
    const res = response.data as ApiResponse
    // 业务码非 "200" 一律 reject，页面内不需要再判断 code
    if (res.code !== '200') {
      ElMessage.error(res.message || 'Error')
      if (res.code === '401') {
        clearTokens()
        router.push('/login')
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
    const bizCode = (error.response?.data as ApiResponse | undefined)?.code

    // 签名/摘要错误不是登录态问题，不能触发刷新 Token，否则会陷入循环
    if (bizCode === 'SIGN_ERROR') {
      ElMessage.error('请求签名失败，请检查本机时间是否准确或签名配置')
      return Promise.reject(error)
    }
    if (bizCode === 'DIGEST_ERROR' || bizCode === 'DIGEST_REQUIRED' || bizCode === 'DIGEST_TOO_LARGE') {
      ElMessage.error((error.response?.data as ApiResponse).message || '请求体校验失败')
      return Promise.reject(error)
    }

    const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean }
    if (error.response?.status === 401 && originalRequest && !originalRequest._retry) {
      if (isRefreshing) {
        return new Promise((resolve) => {
          requests.push((token: string) => {
            originalRequest.headers.set('Authorization', `Bearer ${token}`)
            resolve(service(originalRequest))
          })
        })
      }
      originalRequest._retry = true
      isRefreshing = true
      try {
        const newToken = await refreshTokenFn()
        isRefreshing = false
        requests.forEach((cb) => cb(newToken))
        requests = []
        originalRequest.headers.set('Authorization', `Bearer ${newToken}`)
        return service(originalRequest)
      } catch (refreshError) {
        isRefreshing = false
        requests = []
        ElMessage.error('登录已过期，请重新登录')
        return Promise.reject(refreshError)
      }
    }
    ElMessage.error(error.message || 'Network Error')
    return Promise.reject(error)
  }
)

// 包装 request 函数，提供类型支持
function request<T = any>(config: AxiosRequestConfig): Promise<ApiResponse<T>> {
  return service(config) as Promise<ApiResponse<T>>
}

export default request
export { saveTokens, clearTokens, getAccessToken }
