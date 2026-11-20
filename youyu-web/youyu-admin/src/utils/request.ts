import axios, { type AxiosInstance, type AxiosRequestConfig, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import type { ApiResponse } from '@/types'

// 创建 axios 实例
const service: AxiosInstance = axios.create({
  baseURL: '/api',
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

const refreshTokenFn = async (): Promise<string> => {
  const refreshTokenValue = getRefreshToken()
  if (!refreshTokenValue) throw new Error('No refresh token')
  try {
    const response = await axios.post<ApiResponse<{ accessToken: string; refreshToken?: string }>>(
      '/api/auth/sso/refresh',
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

service.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = getAccessToken()
    if (token && config.headers) {
      config.headers['Authorization'] = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error)
)

service.interceptors.response.use(
  (response: AxiosResponse): any => {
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
    return res
  },
  async (error) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean }
    if (error.response?.status === 401 && originalRequest && !originalRequest._retry) {
      if (isRefreshing) {
        return new Promise((resolve) => {
          requests.push((token: string) => {
            originalRequest.headers!['Authorization'] = `Bearer ${token}`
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
        originalRequest.headers!['Authorization'] = `Bearer ${newToken}`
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
