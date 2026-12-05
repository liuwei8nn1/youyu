import request, { downloadFile } from '@/utils/request'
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
 * 请求来源入口，决定后端校验哪套权限码：
 * - `system`：「用户管理」`/system/user`（平台专属），`system:user:*`
 * - `org`   ：「员工管理」`/org/employee`，`employee:*`
 *
 * 后端 `PermissionCodeResolver` 从 query 的 `scene` 取值，
 * 所以 scene 走 `params` 而非 body，且参与网关签名。
 */
export type EmployeeScene = 'org' | 'system'

/**
 * 分页查询 ——「员工管理」入口（/org/employee）
 */
export function getEmployeeList(params: EmployeeQuery) {
  return request<PageResponse<Employee>>({
    url: '/user/employee/list',
    method: 'get',
    params
  })
}

/**
 * 分页查询 ——「用户管理」入口（/system/user，平台专属）
 */
export function getSystemUserList(params: EmployeeQuery) {
  return request<PageResponse<Employee>>({
    url: '/user/employee/systemList',
    method: 'get',
    params
  })
}

const toExportParams = (params: Omit<EmployeeQuery, 'page' | 'pageSize'>) => ({
  keyword: params.keyword,
  deptId: params.deptId,
  postId: params.postId,
  status: params.status,
  export: 1,
  exportFormat: 'csv'
})

/**
 * 导出 CSV ——「员工管理」入口（同步，直接下载文件）
 * 权限 `employee:view:export`
 */
export function exportEmployees(params: Omit<EmployeeQuery, 'page' | 'pageSize'>) {
  return downloadFile(
    { url: '/user/employee/list', method: 'get', params: toExportParams(params) },
    '员工列表.csv'
  )
}

/**
 * 导出 CSV ——「用户管理」入口（异步）
 * <p>
 * 提交后立即返回下载中心任务 ID，文件由后台生成，完成后到下载中心下载。
 * 权限 `system:user:export`
 *
 * @returns 下载记录 ID（字符串，避免大整数精度问题）
 */
export function exportSystemUsers(params: Omit<EmployeeQuery, 'page' | 'pageSize'>) {
  return request<string>({
    url: '/user/employee/systemList',
    method: 'get',
    params: { ...toExportParams(params), async: 1 }
  })
}

/**
 * 获取员工详情
 */
export function getEmployee(id: number, scene: EmployeeScene) {
  return request<Employee>({
    url: '/user/employee/detail',
    method: 'get',
    params: { id, scene }
  })
}

/**
 * 创建员工（同时创建登录账号）
 */
export function createEmployee(data: CreateEmployeePayload, scene: EmployeeScene) {
  return request<{ employeeId: number; identityId: number }>({
    url: '/user/employee/create',
    method: 'post',
    params: { scene },
    data
  })
}

/**
 * 更新员工（编辑；状态变更走 updateEmployeeStatus，权限同「修改」）
 */
export function updateEmployee(data: UpdateEmployeePayload, scene: EmployeeScene) {
  return request<void>({
    url: '/user/employee/update',
    method: 'post',
    params: { scene },
    data
  })
}

/**
 * 删除员工
 */
export function deleteEmployee(id: number, scene: EmployeeScene) {
  return request<void>({
    url: '/user/employee/delete',
    method: 'post',
    params: { id, scene }
  })
}

/**
 * 查询员工已分配的角色ID（编辑弹窗回显）
 */
export function getEmployeeRoles(id: number, scene: EmployeeScene) {
  return request<number[]>({
    url: '/user/employee/roles',
    method: 'get',
    params: { id, scene }
  })
}

/**
 * 幂等替换员工角色（传全量目标角色，空数组表示清空）
 */
export function replaceEmployeeRoles(id: number, roleIds: number[], scene: EmployeeScene) {
  return request<void>({
    url: '/user/employee/replaceRoles',
    method: 'post',
    params: { scene },
    data: { id, roleIds }
  })
}

/**
 * 启用 / 禁用员工
 */
export function updateEmployeeStatus(
  id: number,
  status: number,
  scene: EmployeeScene,
  reason?: string
) {
  return request<void>({
    url: '/user/employee/updateStatus',
    method: 'post',
    params: { scene },
    data: { id, status, reason }
  })
}

/**
 * 重置员工密码（管理员操作，不要求原密码）
 */
export function resetEmployeePassword(id: number, newPassword: string, scene: EmployeeScene) {
  return request<void>({
    url: '/user/employee/resetPassword',
    method: 'post',
    params: { scene },
    data: { id, newPassword }
  })
}

/**
 * 批量导入员工
 * <p>
 * 服务端不解析 Excel：xls/xlsx 由前端解析成 JSON 行后提交，逐行独立事务处理，
 * 返回「成功数 + 失败行号 / 原因」，一行失败不影响其他行。
 *
 * @param rows 行数据，字段与单个创建一致
 * @param scene 入口（org=员工管理，system=用户管理），决定校验哪套权限码
 */
export function importEmployees(rows: CreateEmployeePayload[], scene: EmployeeScene) {
  return request<import('@/types').ImportEmployeesResult>({
    url: '/user/employee/import',
    method: 'post',
    params: { scene },
    data: { rows }
  })
}
