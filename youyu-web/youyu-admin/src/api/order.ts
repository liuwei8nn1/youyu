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
  /** 商户ID（仅平台身份生效，商户身份由后端按登录上下文强制） */
  merchantId?: string
}

/**
 * 分页查询订单（管理端）
 * <p>
 * 商户员工只能看到本商户订单，平台员工看全量 —— 边界在后端仓储层，不靠前端传参。
 */
export function getOrderList(params: OrderQuery) {
  return request<PageResponse<Order>>({
    url: '/orders/list',
    method: 'get',
    params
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
