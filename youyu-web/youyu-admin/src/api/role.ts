import request from '@/utils/request'
import type { MenuItem, Role } from '@/types'

/**
 * 获取当前调用者可见的角色（平台角色全量、商户角色按 scope 过滤）
 */
export function getRoleList() {
  return request<Role[]>({
    url: '/auth/role-permission/roles',
    method: 'get'
  })
}

/**
 * 获取当前调用者可分配给员工的角色
 * <p>
 * 与 {@link getRoleList} 分开：这个接口只要求分配角色权限，
 * 商户管理员没有 role:view 也能用。
 *
 * @param scene 入口标识：`system`=用户管理（校验 system:user:assign_role），
 *              `org`=员工管理（校验 employee:assign_role）
 */
export function getAssignableRoles(scene: 'org' | 'system') {
  return request<Role[]>({
    url: '/auth/role-permission/assignable',
    method: 'get',
    params: { scene }
  })
}

/**
 * 创建角色
 */
export function createRole(data: Partial<Role>) {
  return request<number>({
    url: '/auth/role-permission/createRole',
    method: 'post',
    data
  })
}

/**
 * 更新角色
 */
export function updateRole(id: number, data: Partial<Role>) {
  return request<void>({
    url: '/auth/role-permission/updateRole',
    method: 'post',
    data: { ...data, roleId: id }
  })
}

/**
 * 删除角色
 */
export function deleteRole(id: number) {
  return request<void>({
    url: '/auth/role-permission/deleteRole',
    method: 'post',
    params: { roleId: id }
  })
}

/**
 * 获取角色已分配的菜单ID列表
 */
export function getRoleMenus(roleId: number) {
  return request<MenuItem[]>({
    url: '/auth/role-permission/getRoleMenus',
    method: 'get',
    params: { roleId }
  })
}

/**
 * 角色分配弹窗的菜单候选集
 * <p>
 * 与菜单管理页的 `getAllMenus` 是同一份数据但权限码不同：这个只要「分配菜单」权限，
 * 商户侧也能用（且已按本店功能上限裁剪）；菜单管理页用 `menu:view`。
 */
export function getAssignableMenus() {
  return request<MenuItem[]>({
    url: '/auth/role-permission/assignableMenus',
    method: 'get'
  })
}

/**
 * 给角色分配菜单
 *
 * @param version 打开弹窗时角色的版本号，用于乐观锁：别人先保存过就返回冲突而不是覆盖
 */
export function assignRoleMenus(roleId: number, menuIds: number[], version?: number) {
  return request<void>({
    url: '/auth/role-permission/assignMenus',
    method: 'post',
    data: { roleId, menuIds, version }
  })
}
