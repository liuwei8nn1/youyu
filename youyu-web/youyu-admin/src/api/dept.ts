import request from '@/utils/request'
import type { Department } from '@/types'

/**
 * 获取部门树
 */
export function getDeptTree() {
  return request<Department[]>({
    url: '/user/dept/tree',
    method: 'get'
  })
}

/**
 * 获取所有部门（平铺）
 */
export function getAllDepts() {
  return request<Department[]>({
    url: '/user/dept/all',
    method: 'get'
  })
}

/**
 * 创建部门
 */
export function createDept(data: Partial<Department>) {
  return request<void>({
    url: '/user/dept/create',
    method: 'post',
    data
  })
}

/**
 * 更新部门
 * <p>
 * 后端入参用 {@code deptId}，前端统一以 {@code id} 标识主键，这里做一次映射。
 */
export function updateDept(data: Partial<Department> & { id: number }) {
  const { id, ...rest } = data
  return request<void>({
    url: '/user/dept/update',
    method: 'post',
    data: { ...rest, deptId: id }
  })
}

/**
 * 删除部门
 */
export function deleteDept(deptId: number) {
  return request<void>({
    url: '/user/dept/delete',
    method: 'post',
    params: { deptId }
  })
}
