import request from '@/utils/request'
import type { PageResponse } from '@/types'

/**
 * 通用配置（`yy_meta`）
 * <p>
 * 作用域取值只有三种含义：`-1` 平台默认（商户没自配时吃这份）、`0` 平台自营这个商户、
 * `>0` 入驻商户。`0` 是直营商户自己的配置，**不会**作为别人的默认值。
 * <p>
 * 两组接口：
 * - 「本商户」这组（`/meta/**`，权限 `meta:*`）：商户维护自己那份，平台员工维护平台自营那份；
 * - 「平台默认」这组（`/meta/default/**`，权限 `meta:default:*`）：仅平台员工。
 */

/** 平台默认配置列表项（一行 = 一种配置类型，未配置也会返回） */
export interface MetaDefault {
  /** 配置类型（MetaType.value） */
  metaType: number
  /** 配置名称（未配置时为枚举常量名） */
  name: string
  /** 配置值（JSON 原文）；未配置为 null */
  value?: string | null
  /** 0-禁用 1-启用；未配置为 null */
  status?: number | null
  /** 是否已配置默认值 */
  configured: boolean
  updateTime?: string | null
}

/** 平台默认配置列表 */
export function listMetaDefaults() {
  return request<MetaDefault[]>({
    url: '/basics/meta/default/list',
    method: 'get'
  })
}

export interface MetaDefaultSaveRequest {
  /** 配置类型（白名单，后端只认 MetaType） */
  metaType: number
  /** 配置名称，留空由后端取类型名 */
  name?: string
  /** 配置值：必须是该类型对应的 JSON */
  value: string
  /** 0-禁用 1-启用，不传默认启用 */
  status?: number
}

/** 保存平台默认配置（没有就建，有就改） */
export function saveMetaDefault(data: MetaDefaultSaveRequest) {
  return request<void>({
    url: '/basics/meta/default/save',
    method: 'post',
    data
  })
}

/** 本商户的配置（列表项不含配置值，看值请调详情） */
export interface MetaConfig {
  id: number
  domain: string
  /** -1=平台默认，0=平台自营，>0=入驻商户 */
  merchantId: number
  metaType: number
  name: string
  /** 0-禁用 1-启用 */
  status: number
  updateTime?: string | null
}

/** 本商户的配置详情（含 JSON 原文，供编辑回显） */
export interface MetaConfigDetail extends MetaConfig {
  value: string
}

export interface MetaConfigQuery {
  page: number
  pageSize: number
  metaType?: number
  name?: string
  status?: number | null
}

export interface MetaConfigSaveRequest {
  metaType: number
  name: string
  /** 必须是该类型对应的 JSON */
  value: string
  status: number
}

/** 分页查询本商户的配置（商户边界由服务端按登录身份强制追加） */
export function pageMetaConfigs(params: MetaConfigQuery) {
  const { page, pageSize, ...body } = params
  return request<PageResponse<MetaConfig>>({
    url: '/basics/meta/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 配置详情（含值） */
export function getMetaConfigDetail(id: number) {
  return request<MetaConfigDetail>({
    url: '/basics/meta/detail',
    method: 'post',
    data: { id }
  })
}

/** 新建配置：归属取当前商户边界，不接受请求体指定商户 */
export function createMetaConfig(data: MetaConfigSaveRequest) {
  return request<void>({
    url: '/basics/meta/create',
    method: 'post',
    data
  })
}

/** 修改配置（类型与归属不可改） */
export function updateMetaConfig(id: number, data: MetaConfigSaveRequest) {
  return request<void>({
    url: '/basics/meta/update',
    method: 'post',
    data: { id, ...data }
  })
}

/** 删除配置（逻辑删除 = 回到继承平台默认） */
export function deleteMetaConfig(id: number) {
  return request<void>({
    url: '/basics/meta/delete',
    method: 'post',
    data: { id }
  })
}
