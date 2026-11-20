import request from '@/utils/request'
import type { LoginRequest, LoginResponse, MenuItem } from '@/types'

/**
 * 用户登录
 * <p>
 * 后端是 {@code @RequestBody LoginRequest}，必须发 JSON；表单编码会直接 415。
 * deviceUniqueId 由 utils/device 生成，后端用它做设备登记，缺失会被参数校验拦下。
 */
export function login(data: LoginRequest) {
  return request<LoginResponse>({
    url: '/auth/sso/login',
    method: 'post',
    data
  })
}

/**
 * 刷新 token
 */
export function refreshToken(refreshToken: string) {
  return request({
    url: '/auth/sso/refresh',
    method: 'post',
    params: { refreshToken }
  })
}

/**
 * 用户登出
 */
export function logout() {
  return request({
    url: '/auth/sso/logout',
    method: 'post'
  })
}

/**
 * 获取当前登录者的菜单树
 * <p>
 * 服务端从 JWT 取 userId/userType，前端不需要（也不允许）传别人的 userId。
 */
export function getUserMenus() {
  return request<MenuItem[]>({
    url: '/auth/role-permission/getUserMenus',
    method: 'get'
  })
}

/**
 * 获取当前登录者的权限码集合（含按钮级 permissionCode）
 */
export function getMyPermissions() {
  return request<string[]>({
    url: '/auth/role-permission/getMyPermissions',
    method: 'get'
  })
}
