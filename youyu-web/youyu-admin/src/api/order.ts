import request from '@/utils/request'
import type { Order, PageRequest, PageResponse } from '@/types'

export interface OrderQuery extends PageRequest {
  /** 订单号（精确匹配） */
  orderNo?: string
  status?: number | null
  /** NORMAL-普通订单，SECKILL-秒杀订单 */
  orderType?: string
  /** 创建时间起（含），格式 YYYY-MM-DDTHH:mm:ss */
  startTime?: string
  /** 创建时间止（含） */
  endTime?: string
}

/**
 * 分页查询订单（管理端）
 * <p>
 * 可见范围由后端按登录身份强制（商户员工本店、平台员工自营 0），不接受商户号入参。
 */
export function getOrderList(params: OrderQuery) {
  return request<PageResponse<Order>>({
    url: '/orders/list',
    method: 'get',
    params
  })
}

/**
 * 总台按商户查询订单（只读）
 * <p>
 * 平台专属入口，商户号显式传，不改变登录身份自己的边界。
 */
export function getPlatformOrderList(merchantId: string, params: OrderQuery) {
  return request<PageResponse<Order>>({
    url: '/orders/platformList',
    method: 'get',
    params: { ...params, merchantId }
  })
}

/**
 * 订单详情（按订单 ID）
 */
export function getOrderDetail(orderId: string) {
  return request<Order>({
    url: '/orders/detail',
    method: 'get',
    params: { orderId }
  })
}
