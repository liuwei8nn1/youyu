import request from '@/utils/request'
import type { MenuItem } from '@/types'

/**
 * 获取全部菜单（平铺，不做 targetUserType 过滤）
 * <p>
 * 管理端需要同时看到 STAFF 与 CUSTOMER 的菜单，前端用 buildTree 自行组装树。
 */
export function getAllMenus() {
  return request<MenuItem[]>({
    url: '/auth/role-permission/menusAll',
    method: 'get'
  })
}

/**
 * 创建菜单
 */
export function createMenu(data: Partial<MenuItem>) {
  return request<number>({
    url: '/auth/role-permission/createMenu',
    method: 'post',
    data
  })
}

/**
 * 更新菜单
 */
export function updateMenu(id: number, data: Partial<MenuItem>) {
  return request<void>({
    url: '/auth/role-permission/updateMenu',
    method: 'post',
    params: { menuId: id },
    data
  })
}

/**
 * 删除菜单
 */
export function deleteMenu(id: number) {
  return request<void>({
    url: '/auth/role-permission/deleteMenu',
    method: 'post',
    params: { menuId: id }
  })
}
