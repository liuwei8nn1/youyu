import request from '@/utils/request'
import type { Message, MessageDetail, PageRequest, PageResponse, UnreadCount } from '@/types'

/**
 * 管理端消息筛选（与后端 MessagePageRequest 对齐；分页走 query string）
 */
export interface MessageQuery extends PageRequest {
  messageKind?: number | null
  category?: number | null
  status?: number | null
  targetUserType?: number | null
  title?: string
  startTime?: string
  endTime?: string
}

/**
 * 消息创建 / 更新入参（对齐 MessageCreateRequest / MessageUpdateRequest）
 */
export interface MessagePayload {
  id?: string
  messageKind?: number
  category: number
  title: string
  content: string
  targetUserType: number
  audienceType: number
  /** 受众取值：指定角色传角色 code，指定商户传商户 ID */
  audienceValue?: string[]
  actionType: number
  linkUrl?: string
  bizType?: string
  bizId?: string
  pinned?: number
  expireTime?: string
}

/** 管理端分页查询消息（含草稿 / 已撤回） */
export function getMessageList(params: MessageQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<Message>>({
    url: '/basics/messages/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 管理端详情（含正文，供编辑回显，不做可见性过滤） */
export function getAdminMessageDetail(id: string) {
  return request<MessageDetail>({
    url: '/basics/messages/detail',
    method: 'post',
    data: { id }
  })
}

/** 创建消息草稿 */
export function createMessage(data: MessagePayload) {
  return request<void>({
    url: '/basics/messages/create',
    method: 'post',
    data
  })
}

/** 更新消息 */
export function updateMessage(data: MessagePayload) {
  return request<void>({
    url: '/basics/messages/update',
    method: 'post',
    data
  })
}

/** 发布消息 */
export function publishMessage(id: string) {
  return request<void>({
    url: '/basics/messages/publish',
    method: 'post',
    data: { id }
  })
}

/** 撤回消息 */
export function withdrawMessage(id: string) {
  return request<void>({
    url: '/basics/messages/withdraw',
    method: 'post',
    data: { id }
  })
}

/** 删除消息（仅草稿） */
export function deleteMessage(id: string) {
  return request<void>({
    url: '/basics/messages/delete',
    method: 'post',
    data: { id }
  })
}

/** 我的消息筛选 */
export interface MyMessageQuery extends PageRequest {
  messageKind?: number | null
  category?: number | null
}

/** 我的消息分页（不含正文） */
export function getMyMessages(params: MyMessageQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<Message>>({
    url: '/basics/my-message/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 未读数 */
export function getUnreadCount() {
  return request<UnreadCount>({
    url: '/basics/my-message/unread-count',
    method: 'post'
  })
}

/** 消息详情（含正文，自动置读） */
export function getMessageDetail(id: string) {
  return request<MessageDetail>({
    url: '/basics/my-message/detail',
    method: 'post',
    data: { id }
  })
}

/** 全部已读（可限定消息类型） */
export function readAllMessages(messageKind?: number) {
  return request<void>({
    url: '/basics/my-message/read-all',
    method: 'post',
    data: { messageKind }
  })
}
