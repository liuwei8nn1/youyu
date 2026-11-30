import request from '@/utils/request'
import type { PageRequest } from '@/types'

/**
 * 下载中心
 * <p>
 * 记录由后端在异步导出完成时写入（`status: GENERATING → SUCCESS / FAIL`），
 * `url` 是查询时实时签发的带令牌地址（有有效期），前端打开即可下载，无需再带请求头。
 */

export type DownloadStatus = 'GENERATING' | 'SUCCESS' | 'FAIL'

export interface DownloadRecord {
  /** 记录ID（字符串，避免大整数精度问题） */
  id: string
  userId?: number
  /** 导出文件名（含扩展名） */
  filename: string
  status: DownloadStatus
  /** 文件大小（字节），SUCCESS 后才有值 */
  size?: number
  /** 失败原因，FAIL 时才有值 */
  failReason?: string
  /** 主类型（领域）：user / order / product */
  type?: string
  /** 次类型：如 system_user_export */
  subType?: string
  remark?: string
  /** 关联文件ID（不是下载地址） */
  fileId?: string
  /** 下载地址（带有效期令牌，SUCCESS 才有值） */
  url?: string
  createTime?: string
  finishTime?: string
}

export interface DownloadRecordQuery extends PageRequest {
  type?: string
  subType?: string
}

/**
 * 下载中心分页结果。
 * <p>
 * 注意字段是 `list` 而非 `records`：该接口返回框架的 `Page`，
 * 它把 `getRecords()` 隐藏、改由 `getList()` 序列化为 `list`。
 */
export interface DownloadRecordPage {
  list: DownloadRecord[]
  total: number
  current: number
  size: number
  pages: number
}

/**
 * 分页查询「我的下载」。
 * <p>
 * 后端强制用当前登录用户 ID 过滤，前端不需要也不能传 userId。
 */
export function pageDownloadRecords(data: DownloadRecordQuery) {
  return request<DownloadRecordPage>({
    url: '/basics/download-records/page',
    method: 'post',
    data
  })
}
