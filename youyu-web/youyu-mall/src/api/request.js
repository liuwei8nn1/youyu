import axios from 'axios'
import router from '@/router'
import { getAccessToken, saveTokens, clearTokens } from '@/store/session'
export { getAccessToken, saveTokens, clearTokens } from '@/store/session'
import { toast } from '@/utils/toast'
import {
  buildSignatureHeaders,
  contentDigest,
  paramDigest,
  serializeRequestBody,
  stringifyParams,
  getAppSecret,
  syncServerTime,
  decryptData
} from './sign'

const BASE_URL = '/api'

// 公开浏览接口在网关是验签豁免路径，直接跳过签名：
// 这样局域网 http 访问（非安全上下文，Web Crypto 不可用）也能正常浏览商品与秒杀
const PUBLIC_PATHS = ['/product/public/', '/seckill/public/']

const service = axios.create({ baseURL: BASE_URL, timeout: 15000 })
const authClient = axios.create({ baseURL: BASE_URL, timeout: 15000 })

let refreshPromise = null

// 网关：access token 过期返回 HTTP 200 + 该码（预期内的会话续期，不应视为错误）
const ACCESS_TOKEN_EXPIRED = '401002'
// 码表未授权（防御性兜底：正常由网关直接返回 HTTP 401）
const UNAUTHORIZED = '401001'

function resolveRequestPath(config) {
  let relativeUrl = config.url || ''
  const params = config.params
  if (params) {
    const query =
      params instanceof URLSearchParams
        ? params.toString()
        : stringifyParams(params)
    if (query) {
      relativeUrl += (relativeUrl.includes('?') ? '&' : '?') + query
    }
    config.params = undefined
  }
  config.url = relativeUrl

  const base = config.baseURL || ''
  if (/^https?:\/\//i.test(relativeUrl)) {
    const url = new URL(relativeUrl)
    return url.pathname + url.search
  }
  return (
    base.replace(/\/+$/, '') + '/' + relativeUrl.replace(/^\/+/, '')
  )
}

function isPublicPath(url) {
  if (!url) return false
  return PUBLIC_PATHS.some((prefix) => url.startsWith(prefix))
}

async function signRequest(config) {
  if (isPublicPath(config.url)) {
    return config
  }

  const serialized = serializeRequestBody(config.data)
  if (serialized.body !== undefined) {
    config.data = serialized.body
    if (serialized.isJson) {
      config.headers.set('Content-Type', 'application/json')
    }
  }

  const path = resolveRequestPath(config)
  const contentType = String(config.headers.get('Content-Type') || '').toLowerCase()
  const isForm =
    serialized.isForm ||
    (typeof serialized.body === 'string' &&
      contentType.includes('application/x-www-form-urlencoded'))
  if (isForm && !contentType) {
    config.headers.set('Content-Type', 'application/x-www-form-urlencoded')
  }

  let digest = ''
  if (serialized.bodyBytes && serialized.bodyBytes.length > 0) {
    digest =
      isForm && typeof serialized.body === 'string'
        ? await paramDigest(path, serialized.body)
        : await contentDigest(serialized.bodyBytes)
  }

  const headers = await buildSignatureHeaders(config.method || 'GET', path, digest)
  Object.entries(headers).forEach(([name, value]) => config.headers.set(name, value))
  return config
}

service.interceptors.request.use((config) => {
  const token = getAccessToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})
service.interceptors.request.use(signRequest)
authClient.interceptors.request.use(signRequest)

function goLogin() {
  const current = router.currentRoute.value
  if (current.path !== '/login') {
    router.push({ path: '/login', query: { redirect: current.fullPath } })
  }
}

async function refreshToken() {
  const response = await authClient.post('/auth/sso/refresh')
  const body = response.data
  if (String(body.code) === '200' && body.data?.accessToken) {
    saveTokens(body.data.accessToken)
    return body.data.accessToken
  }
  throw new Error(body.message || '登录已过期')
}

/**
 * 主动续期 access token（供 SSE fetch 等不走 axios 拦截器的请求复用）。
 * 并发调用共用同一个 refreshPromise；失败时清理登录态并跳登录页。
 */
export async function refreshAccessToken() {
  if (!refreshPromise) {
    refreshPromise = refreshToken()
      .catch((refreshError) => {
        clearTokens()
        toast('登录已过期，请重新登录')
        goLogin()
        throw refreshError
      })
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

/**
 * 用 refresh token 续期后重放原请求。
 * 并发请求共用同一个 refreshPromise，只刷新一次；重放只做一次，避免循环。
 */
async function refreshAndRetry(originalRequest) {
  const currentToken = getAccessToken()
  if (originalRequest._retry || !currentToken) {
    clearTokens()
    goLogin()
    throw new Error('登录已过期')
  }
  originalRequest._retry = true
  // 迟到的过期响应可能仍属于旧 token，直接使用已经续期的 token 重试
  if (originalRequest.headers.get('Authorization') !== `Bearer ${currentToken}`) {
    return service(originalRequest)
  }
  await refreshAccessToken()
  return service(originalRequest)
}

/**
 * 构造带业务码的错误对象。
 * <p>
 * 页面除了文案有时还要业务码做分支（例：429 拿 {@code ext.retryAfterSeconds} 起倒计时），
 * 把 code / ext 挂在 Error 上，页面不用再去翻 response。
 */
function buildBizError(message, body) {
  const err = new Error(message)
  err.bizCode = body?.code
  err.bizExt = body?.ext
  return err
}

service.interceptors.response.use(
  async (response) => {
    syncServerTime(response.headers)

    const res = response.data
    if (String(res.code) !== '200') {
      // access token 过期是正常续期：静默刷新并重放，不弹提示
      if (String(res.code) === ACCESS_TOKEN_EXPIRED) {
        return refreshAndRetry(response.config)
      }
      if (!response.config?.silent) {
        toast(res.message || '服务开小差了，请稍后再试')
      }
      if (String(res.code) === UNAUTHORIZED) {
        clearTokens()
        goLogin()
      }
      return Promise.reject(buildBizError(res.message || '请求失败', res))
    }

    if (response.headers['yy-encrypted'] === '1' && typeof res.data === 'string') {
      try {
        res.data = JSON.parse(await decryptData(res.data, getAppSecret()))
      } catch (e) {
        toast('响应数据解密失败')
        return Promise.reject(new Error('响应数据解密失败'))
      }
    }
    return res.data
  },
  async (error) => {
    const originalRequest = error.config
    const status = error.response?.status
    // 网关验签失败已统一走码表（401001 / 400），不再返回旧字符串 SIGN_ERROR。
    // 时钟偏差是最常见的成因：先用本次响应的 X-Server-Time 校正，偏差确实变了才重签重试一次；
    // 正常未登录 / 令牌无效的 401 偏差约为 0，不会重试，继续走下面的刷新 Token 分支。
    if ((status === 400 || status === 401) && originalRequest && !originalRequest._signRetry) {
      const adjusted = syncServerTime(error.response?.headers)
      if (adjusted) {
        originalRequest._signRetry = true
        return service(originalRequest)
      }
    }

    if (status === 401 && originalRequest) {
      return refreshAndRetry(originalRequest)
    }

    const message =
      error.response?.data?.message || error.message || '网络异常，请稍后再试'
    if (!originalRequest?.silent) {
      toast(message)
    }
    return Promise.reject(buildBizError(message, error.response?.data))
  }
)

export default service
