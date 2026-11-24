import request from '@/utils/request'
import type { PageRequest, PageResponse, Post } from '@/types'

export interface PostQuery extends PageRequest {
  keyword?: string
  status?: number | null
  /** 按商户筛选（平台管理员可用） */
  merchantId?: number
  /** 只看平台岗位（平台管理员可用） */
  platformOnly?: boolean
}

export interface PostPayload {
  id?: number
  postCode?: string
  postName: string
  sortOrder?: number
  status?: number
  remark?: string
}

/**
 * 分页查询岗位
 */
export function getPostList(params: PostQuery) {
  return request<PageResponse<Post>>({
    url: '/user/post/list',
    method: 'get',
    params
  })
}

/**
 * 全部岗位（下拉用）
 */
export function getAllPosts() {
  return request<Post[]>({
    url: '/user/post/all',
    method: 'get'
  })
}

/**
 * 岗位详情
 */
export function getPost(id: number) {
  return request<Post>({
    url: '/user/post/detail',
    method: 'get',
    params: { id }
  })
}

/**
 * 创建岗位
 */
export function createPost(data: PostPayload) {
  return request<number>({
    url: '/user/post/create',
    method: 'post',
    data
  })
}

/**
 * 更新岗位
 */
export function updatePost(data: PostPayload) {
  return request<void>({
    url: '/user/post/update',
    method: 'post',
    data
  })
}

/**
 * 删除岗位（被员工引用时后端拒绝）
 */
export function deletePost(postId: number) {
  return request<void>({
    url: '/user/post/delete',
    method: 'post',
    params: { postId }
  })
}
