import request from '@/utils/request'
import type { PageResponse } from '@/types'

/** 商户下拉项（对齐 MerchantVO） */
export interface MerchantOption {
  id: string
  merchantName: string
}

/**
 * 商户下拉
 * <p>平台员工可获取全部；商户员工只会拿到自己所属的那个商户。</p>
 */
export function getMerchantOptions() {
  return request<PageResponse<MerchantOption>>({
    url: '/user/merchant/list',
    method: 'get',
    params: { pageNum: 1, pageSize: 200, status: 1 }
  })
}
