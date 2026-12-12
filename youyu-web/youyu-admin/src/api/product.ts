import request from '@/utils/request'
import type { PageRequest, PageResponse, Product } from '@/types'

export interface ProductQuery extends PageRequest {
  /** 商品名称（模糊） */
  productName?: string
  /** 1-上架 0-下架 */
  status?: number | null
}

export interface ProductPayload {
  productName: string
  description?: string
  price: number
  stock: number
}

/**
 * 分页查询商品
 * <p>
 * 可见范围由后端按登录身份强制（商户员工本店、平台员工自营 0），不接受商户号入参。
 */
export function getProductList(params: ProductQuery) {
  return request<PageResponse<Product>>({
    url: '/product/list',
    method: 'get',
    params
  })
}

/**
 * 总台按商户查询商品（只读）
 * <p>
 * 平台专属入口，商户号显式传，不改变登录身份自己的边界。
 */
export function getPlatformProductList(merchantId: string, params: ProductQuery) {
  return request<PageResponse<Product>>({
    url: '/product/platformList',
    method: 'get',
    params: { ...params, merchantId }
  })
}

/**
 * 创建商品（归属当前登录商户）
 */
export function createProduct(data: ProductPayload) {
  return request<string>({
    url: '/product/create',
    method: 'post',
    params: data
  })
}

/**
 * 更新商品基础信息（名称/描述/价格）
 * <p>
 * version 用编辑回显时的值回传：两个人同时编辑同一商品，后提交的会拿到「数据已被他人更新」的提示，
 * 而不是把对方刚改的价格悄悄覆盖掉。
 */
export function updateProduct(productId: string, data: Omit<ProductPayload, 'stock'> & { version?: number }) {
  return request<void>({
    url: '/product/update',
    method: 'post',
    params: { productId, ...data }
  })
}

/** 上下架 */
export function putProductOnShelf(productId: string) {
  return request<void>({
    url: '/product/putOnShelf',
    method: 'post',
    params: { productId }
  })
}

/** 下架 */
export function takeProductOffShelf(productId: string) {
  return request<void>({
    url: '/product/takeOffShelf',
    method: 'post',
    params: { productId }
  })
}

/** 删除（逻辑删除） */
export function deleteProduct(productId: string) {
  return request<void>({
    url: '/product/delete',
    method: 'post',
    params: { productId }
  })
}

/**
 * 调整库存（运营补货/盘点）
 * @param delta 正数入库、负数出库，不能为 0
 */
export function adjustProductStock(productId: string, delta: number, remark?: string) {
  return request<void>({
    url: '/product/adjustStock',
    method: 'post',
    params: { productId, delta, remark }
  })
}
