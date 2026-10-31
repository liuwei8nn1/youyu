import request from '@/utils/request'
import type { EnumOptionMap } from '@/types'

/**
 * 获取枚举元数据
 *
 * @param types 枚举类型名，多个用英文逗号分隔，如 MenuType,PermissionLevel
 */
export function getEnums(types: string) {
  return request<EnumOptionMap>({
    url: '/auth/enums',
    method: 'get',
    params: { types }
  })
}
