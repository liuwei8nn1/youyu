import { defineStore } from 'pinia'
import { ref } from 'vue'
import { login as loginApi, logout as logoutApi, getUserMenus, getMyPermissions } from '@/api/auth'
import { saveTokens, clearTokens } from '@/utils/request'
import router, { resetRouter } from '@/router'
import type { UserInfo, MenuItem, LoginRequest } from '@/types'

/**
 * 剪掉隐藏/停用的菜单，以及子节点全被剪空的目录
 * <p>
 * 侧边栏与动态路由共用这份数据：菜单表里的 visible=0 用于下线没有页面的入口，
 * 不能只靠页面自行判断，否则路由仍可通过地址直接访问。
 */
function pruneMenus(list: MenuItem[]): MenuItem[] {
  return list
    .filter((menu) => menu.visible === 1 && menu.status === 1)
    .map((menu) => ({ ...menu, children: menu.children ? pruneMenus(menu.children) : undefined }))
    .filter((menu) => menu.type !== 1 || (menu.children?.length ?? 0) > 0)
}

export const useUserStore = defineStore('user', () => {
  const token = ref<string>(localStorage.getItem('accessToken') || '')
  const refreshTokenValue = ref<string>(localStorage.getItem('refreshToken') || '')

  // 从 localStorage 恢复用户信息
  const savedUserInfo = localStorage.getItem('userInfo')
  const userInfo = ref<UserInfo | null>(savedUserInfo ? JSON.parse(savedUserInfo) : null)

  const menus = ref<MenuItem[]>([])
  const roles = ref<string[]>([])
  /**
   * 按钮级权限码集合
   * <p>
   * 刷新页面后动态路由先于组件渲染执行 beforeEach，所以必须在 addRoute 之前拉取，
   * 否则 v-permission 会按空集合把按钮全部移除。
   */
  const permissions = ref<string[]>([])
  const permissionLoaded = ref(false)

  /**
   * 登录
   */
  async function login(loginForm: LoginRequest) {
    try {
      const res = await loginApi(loginForm)
      const { accessToken, refreshToken, userId, username, userType, roles: userRoles } = res.data

      saveTokens(accessToken, refreshToken)
      token.value = accessToken
      refreshTokenValue.value = refreshToken

      const userData: UserInfo = { userId, username, userType }
      userInfo.value = userData
      localStorage.setItem('userInfo', JSON.stringify(userData))

      roles.value = userRoles || []

      return { success: true }
    } catch (error: any) {
      console.error('Login error:', error)
      return { success: false, message: error.message || '登录失败' }
    }
  }

  /**
   * 获取当前登录者的菜单树
   */
  async function fetchMenus() {
    if (!token.value) {
      console.warn('Token not available')
      return []
    }
    const res = await getUserMenus()
    menus.value = pruneMenus(res.data || [])
    return menus.value
  }

  /**
   * 获取当前登录者的权限码集合
   */
  async function fetchPermissions(force = false) {
    if (permissionLoaded.value && !force) {
      return permissions.value
    }
    const res = await getMyPermissions()
    permissions.value = res.data || []
    permissionLoaded.value = true
    return permissions.value
  }

  /**
   * 是否拥有某个权限码（v-permission 指令与页面内判断共用）
   */
  function hasPermission(code?: string) {
    if (!code) return true
    return permissions.value.includes(code)
  }

  /**
   * 登出
   */
  async function logout() {
    try {
      await logoutApi()
    } catch (error) {
      console.error('Logout error:', error)
    } finally {
      clearUserState()
      router.push('/login')
    }
  }

  /**
   * 重置用户状态
   */
  function resetUserState() {
    clearUserState()
  }

  function clearUserState() {
    clearTokens()
    localStorage.removeItem('userInfo')
    token.value = ''
    refreshTokenValue.value = ''
    userInfo.value = null
    menus.value = []
    roles.value = []
    permissions.value = []
    permissionLoaded.value = false

    resetRouter()
  }

  return {
    token,
    refreshToken: refreshTokenValue,
    userInfo,
    menus,
    roles,
    permissions,
    login,
    fetchMenus,
    fetchPermissions,
    hasPermission,
    logout,
    resetUserState
  }
})
