import request from '@/utils/request'
import type { EnumOptionMap } from '@/types'

/**
 * 获取 auth 服务的枚举元数据
 *
 * @param types 枚举类型名，多个用英文逗号分隔，统一小驼峰，如 menuType,userType
 */
export function getAuthEnums(types?: string) {
  return request<EnumOptionMap>({
    url: '/auth/common/enums',
    method: 'get',
    params: { types }
  })
}

/**
 * 获取 user 服务的枚举元数据
 */
export function getUserEnums(types?: string) {
  return request<EnumOptionMap>({
    url: '/user/common/enums',
    method: 'get',
    params: { types }
  })
}

/**
 * 获取 basics 服务的枚举元数据（消息域 messageKind / messageStatus 等）
 */
export function getBasicsEnums(types?: string) {
  return request<EnumOptionMap>({
    url: '/basics/common/enums',
    method: 'get',
    params: { types }
  })
}
