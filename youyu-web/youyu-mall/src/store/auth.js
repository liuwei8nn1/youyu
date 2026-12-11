import { login as loginApi, logout as logoutApi, register as registerApi } from '@/api/mall'
import { session, saveTokens, clearTokens } from './session'

const DEVICE_KEY = 'mallDeviceId'
const USER_KEY = 'mallUser'

function getDeviceId() {
  let id = localStorage.getItem(DEVICE_KEY)
  if (!id) {
    const suffix =
      typeof crypto !== 'undefined' && crypto.randomUUID
        ? crypto.randomUUID().replace(/-/g, '')
        : Math.random().toString(36).slice(2)
    id = `WEB_H5_${suffix}`
    localStorage.setItem(DEVICE_KEY, id)
  }
  return id
}

export const auth = Object.assign(session, {
  isLogin() {
    return !!this.token
  },

  async login(credential, password) {
    const data = await loginApi({
      deviceUniqueId: getDeviceId(),
      clientType: 'WEB_H5',
      loginType: 'USERNAME',
      credential,
      password,
      userType: 1,
      rememberMe: true
    })
    return this.applyLoginData(data)
  },

  /**
   * 手机号 + 短信验证码登录（验证码由 /auth/sms/send 下发，Mock 网关只打日志）
   */
  async loginByPhone(phone, verifyCode) {
    const data = await loginApi({
      deviceUniqueId: getDeviceId(),
      clientType: 'WEB_H5',
      loginType: 'PHONE',
      credential: phone,
      verifyCode,
      userType: 1,
      rememberMe: true
    })
    return this.applyLoginData(data)
  },

  /** 统一落地登录响应：Token、内存状态、localStorage */
  applyLoginData(data) {
    this.token = data.accessToken
    this.userId = data.userId
    this.username = data.username
    this.userType = data.userType
    saveTokens(data.accessToken)
    localStorage.setItem(
      USER_KEY,
      JSON.stringify({ userId: data.userId, username: data.username, userType: data.userType })
    )
    return data
  },

  async register(payload) {
    return registerApi(payload)
  },

  async logout() {
    try {
      await logoutApi()
    } catch (e) {
      // 登出接口失败不阻塞本地清理：token 过期（200 + 401002）或刷新失败都会让登出请求抛错
    }
    clearTokens()
  }
})
