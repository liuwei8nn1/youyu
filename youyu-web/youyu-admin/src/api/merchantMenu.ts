import request from '@/utils/request'
import type { MenuItem } from '@/types'

/**
 * 某商户当前可用的菜单ID（平台侧「功能权限」弹窗回显）
 */
export function getMerchantMenus(merchantId: number | string) {
  return request<number[]>({
    url: '/auth/merchant-menu/menus',
    method: 'get',
    params: { merchantId }
  })
}

/**
 * 平台可配置的菜单全集（B 端 + 「平台与商户」档，平台专属菜单不会出现）
 */
export function getConfigurableMenus() {
  return request<MenuItem[]>({
    url: '/auth/merchant-menu/configurable',
    method: 'get'
  })
}

/**
 * 全量替换某商户的可用菜单（勾选 = 可用）
 */
export function saveMerchantMenus(merchantId: number | string, menuIds: number[]) {
  return request<void>({
    url: '/auth/merchant-menu/save',
    method: 'post',
    data: { merchantId, menuIds }
  })
}
