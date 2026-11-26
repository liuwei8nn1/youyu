import request from '@/utils/request'

/**
 * 用户资料（个人中心）
 * <p>
 * 头像走文件服务：上传后拿到的 `fileId` 提交给 `avatar` 字段，读取时后端会换成访问地址。
 * 前端展示用 `avatar`（URL），提交用 `avatarFileId` —— URL 带有效期，不能写回库。
 */

export interface UserProfile {
  id: string
  identityId: string
  username: string
  nickname?: string
  /** 头像访问地址（带有效期令牌，可直接用于 img src） */
  avatar?: string
  /** 头像对应的文件ID（重新提交时用这个） */
  avatarFileId?: string
  email?: string
  phone?: string
  gender?: number
  birthday?: string
  signature?: string
  createTime?: string
  updateTime?: string
}

export interface SaveUserProfilePayload {
  nickname?: string
  /** 头像文件ID（不是 URL） */
  avatar?: string
  email?: string
  phone?: string
  gender?: number
  birthday?: string
  signature?: string
}

/** 获取当前登录用户的资料 */
export function getUserProfile() {
  return request<UserProfile>({
    url: '/user/profile',
    method: 'get'
  })
}

/** 保存或更新当前登录用户的资料 */
export function saveUserProfile(data: SaveUserProfilePayload) {
  return request<void>({
    url: '/user/profile',
    method: 'post',
    data
  })
}
