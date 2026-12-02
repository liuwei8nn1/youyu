import request, { downloadFile } from '@/utils/request'
import type { OperLog, PageResponse } from '@/types'

/**
 * 操作日志筛选条件（与后端 OperLogPageQuery 对齐；分页参数走 query string）
 */
export interface OperLogQuery {
  page: number
  pageSize: number
  module?: string
  operatorId?: number
  operatorType?: number | null
  status?: number | null
  ip?: string
  /** ISO 时间串，如 2026-12-01T00:00:00 */
  startTime?: string
  endTime?: string
}

type OperLogFilters = Omit<OperLogQuery, 'page' | 'pageSize'>

/**
 * 分页查询操作日志
 * <p>
 * 权限 operlog:view；平台员工看全平台，商户员工只能看本商户（服务端强制）。
 */
export function getOperLogs(params: OperLogQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<OperLog>>({
    url: '/basics/oper-logs/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/**
 * 导出操作日志（CSV，同步下载）
 * <p>
 * 权限 operlog:view:export：与查询同一接口，额外带 export=1。
 */
export function exportOperLogs(filters: OperLogFilters) {
  return downloadFile(
    {
      url: '/basics/oper-logs/page',
      method: 'post',
      params: { export: 1, exportFormat: 'csv' },
      data: filters
    },
    '操作日志.csv'
  )
}
