import request from '@/utils/request'
import type { DeadLetterRecord, DeadLetterStats, PageResponse } from '@/types'

/**
 * 死信查询条件（与后端 DeadLetterQuery 对齐；分页参数走 query string）
 */
export interface DeadLetterQuery {
  page: number
  pageSize: number
  status?: number | null
  topic?: string
  keyword?: string
  /** ISO 时间串，如 2026-12-01T00:00:00 */
  startTime?: string
  endTime?: string
}

const base = (service: string) => `/${service}/mq-dead-letter`

/**
 * 各状态死信数量
 * <p>
 * 权限 mqdead:view；路由到目标服务，服务端只统计自己的记录。
 */
export function getDeadLetterStats(service: string) {
  return request<DeadLetterStats>({
    url: `${base(service)}/stats`,
    method: 'get'
  })
}

/**
 * 分页查询死信记录（不含消息体）
 */
export function getDeadLetterPage(service: string, params: DeadLetterQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<DeadLetterRecord>>({
    url: `${base(service)}/page`,
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/**
 * 查看单条死信详情（含消息体）
 */
export function getDeadLetterDetail(service: string, id: number) {
  return request<DeadLetterRecord>({
    url: `${base(service)}/detail`,
    method: 'get',
    params: { id }
  })
}

/**
 * 单条重放（立即重新投递，保留 tag / key）
 * <p>
 * 权限 mqdead:retry
 */
export function replayDeadLetter(service: string, id: number) {
  return request<boolean>({
    url: `${base(service)}/replay`,
    method: 'post',
    params: { id }
  })
}

/**
 * 批量重放当前服务下的待处理死信
 * <p>
 * 权限 mqdead:retry；limit 上限 500，默认 100。
 */
export function replayAllDeadLetters(service: string, limit?: number) {
  return request<number>({
    url: `${base(service)}/replay-all`,
    method: 'post',
    params: { limit }
  })
}

/**
 * 标记忽略（不再重放，保留记录）
 * <p>
 * 权限 mqdead:retry
 */
export function ignoreDeadLetter(service: string, id: number) {
  return request<number>({
    url: `${base(service)}/ignore`,
    method: 'post',
    params: { id }
  })
}

/**
 * 删除死信记录
 * <p>
 * 权限 mqdead:delete
 */
export function deleteDeadLetter(service: string, id: number) {
  return request<number>({
    url: `${base(service)}/delete`,
    method: 'post',
    params: { id }
  })
}
