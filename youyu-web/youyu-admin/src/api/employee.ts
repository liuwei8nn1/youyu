import request from '@/utils/request'
import type { Employee, PageRequest, PageResponse } from '@/types'

export interface EmployeeQuery extends PageRequest {
  keyword?: string
  deptId?: number | null
  postId?: number | null
  status?: number | null
}

export interface CreateEmployeePayload {
  username: string
  password: string
  phone?: string
  email?: string
  deptId?: number | null
  postId?: number | null
  status?: number
  roleIds?: number[]
}

export interface UpdateEmployeePayload {
  id: number
  phone?: string
  email?: string
  deptId?: number | null
  postId?: number | null
  status?: number
}

/**
 * 分页查询员工列表
 */
export function getEmployeeList(params: EmployeeQuery) {
  return request<PageResponse<Employee>>({
    url: '/user/employee/list',
    method: 'get',
    params
  })
}

/**
 * 获取员工详情
 */
export function getEmployee(id: number) {
  return request<Employee>({
    url: `/user/employee/${id}`,
    method: 'get'
  })
}

/**
 * 创建员工（同时创建登录账号）
 */
export function createEmployee(data: CreateEmployeePayload) {
  return request<{ employeeId: number; identityId: number }>({
    url: '/user/employee/create',
    method: 'post',
    data
  })
}

/**
 * 更新员工
 */
export function updateEmployee(data: UpdateEmployeePayload) {
  return request<void>({
    url: '/user/employee/update',
    method: 'post',
    data
  })
}

/**
 * 删除员工
 */
export function deleteEmployee(id: number) {
  return request<void>({
    url: '/user/employee/delete',
    method: 'post',
    params: { id }
  })
}

/**
 * 查询员工已分配的角色ID
 */
export function getEmployeeRoles(id: number) {
  return request<number[]>({
    url: `/user/employee/${id}/roles`,
    method: 'get'
  })
}

/**
 * 幂等替换员工角色（传全量目标角色，空数组表示清空）
 */
export function replaceEmployeeRoles(id: number, roleIds: number[]) {
  return request<void>({
    url: `/user/employee/${id}/roles`,
    method: 'put',
    data: { roleIds }
  })
}

/**
 * 启用 / 禁用员工
 */
export function updateEmployeeStatus(id: number, status: number, reason?: string) {
  return request<void>({
    url: `/user/employee/${id}/status`,
    method: 'post',
    data: { status, reason }
  })
}

/**
 * 重置员工密码（管理员操作，不要求原密码）
 */
export function resetEmployeePassword(id: number, newPassword: string) {
  return request<void>({
    url: `/user/employee/${id}/reset-password`,
    method: 'post',
    data: { newPassword }
  })
}
