/**
 * 通用 API 响应类型
 * <p>
 * `code` 是字符串：请求层已对非 "200" 直接 reject，
 * 页面里不要再用 `== 200` 比较，会产生 TS2367（string 与 number 无重叠）。
 */
export interface ApiResponse<T = any> {
  code: string
  message: string
  data: T
}

/**
 * 用户信息类型
 */
export interface UserInfo {
  userId: string
  username: string
  userType: number
}

/**
 * 登录请求参数
 * <p>
 * userId 在后端 LoginVO 中是 String（避免 JS 丢 Long 精度）；
 * deviceUniqueId 必填，用于设备登记。
 */
export interface LoginRequest {
  credential: string
  password: string
  loginType: string
  userType: number
  deviceUniqueId: string
  /** 是否记住登录：true 走长有效期，false 为会话级（关闭浏览器失效） */
  rememberMe?: boolean
}

/**
 * 登录响应数据
 * <p>
 * Web 场景 refreshToken 只下发 HttpOnly Cookie，响应体里为 null。
 */
export interface LoginResponse {
  accessToken: string
  refreshToken?: string
  userId: string
  username: string
  userType: number
  roles?: string[]
}

/**
 * 分页请求参数（后端 ProxyRequest 读取 page / pageSize）
 */
export interface PageRequest {
  page: number
  pageSize: number
}

/**
 * 分页响应数据
 */
export interface PageResponse<T> {
  records: T[]
  total: number
  size: number
  current: number
  pages: number
}

/**
 * 菜单项类型（对齐 MenuVO）
 */
export interface MenuItem {
  id: number
  parentId: number
  name: string
  path?: string
  component?: string
  icon?: string
  permissionCode?: string
  type: number // 1:目录 2:菜单 3:按钮
  targetUserType: number
  visible: number // 0:隐藏 1:显示
  status: number
  sortOrder: number
  redirect?: string
  children?: MenuItem[]
}

/**
 * 角色类型（对齐 RoleVO）
 */
export interface Role {
  id: number
  roleCode: string
  roleName: string
  description?: string
  userType: number
  scope: number
  status: number
  sortOrder: number
  createTime?: string
  updateTime?: string
}

/**
 * 部门类型（对齐 DeptVO，主键为 number）
 */
export interface Department {
  id: number
  merchantId?: number // 0 表示平台
  parentId: number
  deptName: string
  deptCode?: string
  leader?: string
  phone?: string
  email?: string
  sortOrder: number
  status: number
  children?: Department[]
}

/**
 * 员工类型（对齐 EmployeeVO，主键为 number）
 */
export interface Employee {
  id: number
  identityId?: number | null
  merchantId?: number // 0 表示平台
  owner: boolean
  username: string
  phone?: string
  email?: string
  deptId?: number | null
  postId?: number | null
  status: number
  hireDate?: string
}

/**
 * 岗位类型（对齐 PostVO）
 */
export interface Post {
  id: number
  merchantId?: number // 0 表示平台
  /** 所属商户名称（平台岗位为空） */
  merchantName?: string
  postCode: string
  postName: string
  sortOrder: number
  status: number
  remark?: string
}

/**
 * 枚举元数据项
 */
export interface EnumOption {
  name: string
  value: string | number
  label: string
}

/**
 * 枚举元数据：类型名 -> 选项列表
 */
export type EnumOptionMap = Record<string, EnumOption[]>
