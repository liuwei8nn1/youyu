import request from '@/utils/request'
import type { PageRequest, PageResponse, SeckillActivity } from '@/types'

/**
 * 秒杀活动请求体（对齐 SeckillActivityRequest）
 * <p>
 * merchantId 不接受前端传入：活动归属由后端从商品继承，
 * 商户员工提交的商品若不是本商户的，后端直接拒绝。
 */
export interface SeckillActivityPayload {
  /** 更新时必填 */
  id?: string
  productId: number
  startTime: string
  endTime: string
  stock: number
  limitPerUser: number
  seckillPrice: number
}

/**
 * 活动分页列表（后端按身份裁剪：平台看全量，商户只看本店）
 */
export function getSeckillActivities(params: PageRequest) {
  return request<PageResponse<SeckillActivity>>({
    url: '/seckill/list',
    method: 'get',
    params
  })
}

/**
 * 活动详情
 */
export function getSeckillActivity(id: string) {
  return request<SeckillActivity>({
    url: '/seckill/detail',
    method: 'get',
    params: { id }
  })
}

/**
 * 创建活动（同时把库存预热到 Redis）
 */
export function createSeckillActivity(data: SeckillActivityPayload) {
  return request<void>({
    url: '/seckill/save',
    method: 'post',
    data
  })
}

/**
 * 更新活动（按新库存重新预热 Redis）
 */
export function updateSeckillActivity(data: SeckillActivityPayload) {
  return request<void>({
    url: '/seckill/update',
    method: 'post',
    data
  })
}

/**
 * 删除活动（同时清 Redis 活动与库存 Key）
 */
export function deleteSeckillActivity(id: string) {
  return request<void>({
    url: '/seckill/delete',
    method: 'post',
    params: { id }
  })
}
