import request from '@/utils/request'
import type { CompensationRecord, CompensationStats, PageResponse } from '@/types'

/**
 * 补偿查询条件（与后端 CompensationQuery 对齐；分页参数走 query string）
 */
export interface CompensationQuery {
  page: number
  pageSize: number
  status?: number | null
  topic?: string
  keyword?: string
  /** ISO 时间串，如 2026-12-01T00:00:00 */
  startTime?: string
  endTime?: string
}

const base = (service: string) => `/${service}/mq-compensation`

/**
 * 各状态补偿记录数量
 * <p>
 * 权限 mqcomp:view；路由到目标服务，服务端只统计自己的记录。
 */
export function getCompensationStats(service: string) {
  return request<CompensationStats>({
    url: `${base(service)}/stats`,
    method: 'get'
  })
}

/**
 * 分页查询补偿记录（不含消息体）
 */
export function getCompensationPage(service: string, params: CompensationQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<CompensationRecord>>({
    url: `${base(service)}/page`,
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/**
 * 查看单条补偿详情（含消息体）
 */
export function getCompensationDetail(service: string, id: number) {
  return request<CompensationRecord>({
    url: `${base(service)}/detail`,
    method: 'get',
    params: { id }
  })
}

/**
 * 单条重放（仅失败记录）
 * <p>
 * 权限 mqcomp:retry
 */
export function requeueCompensation(service: string, id: number) {
  return request<number>({
    url: `${base(service)}/requeue`,
    method: 'post',
    params: { id }
  })
}

/**
 * 批量重放当前服务下的失败记录
 * <p>
 * 权限 mqcomp:retry；limit 上限 500，默认 100。
 */
export function requeueFailedCompensations(service: string, limit?: number) {
  return request<number>({
    url: `${base(service)}/requeue-failed`,
    method: 'post',
    params: { limit }
  })
}
