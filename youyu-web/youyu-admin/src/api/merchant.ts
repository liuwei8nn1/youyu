import request from '@/utils/request'
import type { Merchant, PageResponse } from '@/types'

/** 商户下拉项（对齐 MerchantVO） */
export interface MerchantOption {
  id: string
  merchantName: string
}

export interface MerchantQuery {
  page: number
  pageSize: number
  keyword?: string
  status?: number | null
}

/**
 * 开通商户请求
 * <p>
 * 开通 = 建商户 + 建主账号，所以必须带 owner 的登录名与初始密码；
 * 主账号首次登录会被强制改密。
 */
export interface CreateMerchantPayload {
  merchantName: string
  merchantCode: string
  logo?: string
  banner?: string
  description?: string
  contactName?: string
  contactPhone?: string
  status?: number
  ownerUsername: string
  ownerPassword: string
  ownerPhone?: string
  ownerEmail?: string
}

export interface UpdateMerchantPayload {
  id: string
  merchantName?: string
  merchantCode?: string
  logo?: string
  banner?: string
  description?: string
  contactName?: string
  contactPhone?: string
  status?: number
  /** 乐观锁版本号：编辑回显时带回，两人同时改同一商户时后提交的会被拒绝 */
  version?: number
}

/**
 * 商户下拉
 * <p>平台员工可获取全部；商户员工只会拿到自己所属的那个商户。</p>
 */
export function getMerchantOptions() {
  return request<PageResponse<MerchantOption>>({
    url: '/user/merchant/list',
    method: 'get',
    params: { page: 1, pageSize: 200, status: 1 }
  })
}

/**
 * 分页查询商户
 */
export function getMerchantList(params: MerchantQuery) {
  return request<PageResponse<Merchant>>({
    url: '/user/merchant/list',
    method: 'get',
    params
  })
}

/**
 * 开通商户（建商户 + 初始化主账号 / 默认部门 / 默认岗位 / MERCHANT_OWNER 角色）
 */
export function createMerchant(data: CreateMerchantPayload) {
  return request<Record<string, number>>({
    url: '/user/merchant/create',
    method: 'post',
    data
  })
}

/**
 * 修改商户资料
 */
export function updateMerchant(data: UpdateMerchantPayload) {
  return request<void>({
    url: '/user/merchant/update',
    method: 'post',
    data
  })
}

/**
 * 变更营业状态（仅平台）
 */
export function changeMerchantStatus(merchantId: string, status: number) {
  return request<void>({
    url: '/user/merchant/changeStatus',
    method: 'post',
    params: { merchantId, status }
  })
}

/**
 * 删除商户（仅平台，不级联清理名下数据）
 */
export function deleteMerchant(merchantId: string) {
  return request<boolean>({
    url: '/user/merchant/delete',
    method: 'post',
    params: { merchantId }
  })
}
