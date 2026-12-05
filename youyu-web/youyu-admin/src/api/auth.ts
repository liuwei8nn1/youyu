import request from '@/utils/request'
import type { LoginRequest, LoginResponse, LoginLog, MenuItem, OnlineUser, PageResponse } from '@/types'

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

/**
 * 修改自己的密码
 * <p>
 * 身份取自登录态（后端读 JWT 的 sid），请求体只传原密码与新密码。
 * 改密成功后当前 Token 仍带着「必须改密」标记，所以调用方应引导重新登录。
 */
export function changePassword(oldPassword: string, newPassword: string) {
  return request<void>({
    url: '/auth/user/changePassword',
    method: 'post',
    data: { oldPassword, newPassword }
  })
}

export interface LoginLogQuery {
  page: number
  pageSize: number
  username?: string
  ip?: string
  /** true=只看成功，false=只看失败，不传=全部 */
  success?: boolean | null
  /** ISO 时间串，如 2026-11-30T00:00:00 */
  startTime?: string
  endTime?: string
}

/**
 * 分页查询登录日志（仅平台员工）
 */
export function getLoginLogs(params: LoginLogQuery) {
  return request<PageResponse<LoginLog>>({
    url: '/auth/login-log/list',
    method: 'get',
    params
  })
}

export interface OnlineUserQuery {
  page: number
  pageSize: number
  keyword?: string
  /**
   * 终端筛选：细类 code（WEB_PC）或大类 code（WEB）。
   * 两个下拉共用一个参数，细类优先，由后端展开成大类的细类列表。
   */
  clientType?: string
}

/**
 * 分页查询已登录设备（仅平台员工）
 */
export function getOnlineUsers(params: OnlineUserQuery) {
  return request<PageResponse<OnlineUser>>({
    url: '/auth/online/list',
    method: 'get',
    params
  })
}

/**
 * 强制某台设备下线
 * <p>
 * 三个标识都走请求体：POST 不把标识符放路径（见《开发规范》接口路径规范）。
 */
export function kickOnlineUser(identityId: string, userType: number, deviceId: string) {
  return request<void>({
    url: '/auth/online/kick',
    method: 'post',
    data: { identityId, userType, deviceId }
  })
}
