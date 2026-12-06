import axios from 'axios'

const http = axios.create({
  baseURL: '/api',
  timeout: 10000
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (!body || String(body.code) !== '200') {
      throw new Error(body?.message || '服务开小差了，请稍后再试')
    }
    return body.data
  },
  (error) => {
    const message =
      error?.response?.data?.message || error.message || '网络异常，请稍后再试'
    return Promise.reject(new Error(message))
  }
)

export default http
