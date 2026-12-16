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
  /** 结构化附加信息，如限流剩余秒数；多数接口不使用 */
  ext?: unknown
}

/**
 * 用户信息类型
 */
export interface UserInfo {
  userId: string
  username: string
  userType: number
  /**
   * 所属商户ID（String，避免丢精度）：'0' = 平台员工，正整数 = 商户员工，空 = 顾客
   * <p>
   * 平台/商户视角用它直接判断，不要用「有没有某个权限码」反推。
   */
  merchantId?: string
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
  /** 终端类型 code（与后端 TerminalType 对齐），只有端自己知道，服务端不用 UA 猜 */
  clientType: string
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
  /** 所属商户ID：'0' = 平台员工，正整数 = 商户员工，空 = 顾客 */
  merchantId?: string
  roles?: string[]
  /** 是否必须先修改密码（初始密码 / 管理员重置后为 true） */
  mustChangePassword?: boolean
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
  /** 后端 framework Page 统一序列化为 list（records 被 @JsonIgnore） */
  list: T[]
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
  scope?: number // 1:仅平台 2:平台与商户（只有两态）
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
  /** 所属商户ID：0 表示平台 */
  merchantId?: number
  /** 是否系统内置：1 时禁止删除、禁止调整菜单权限 */
  builtin?: number
  /** 数据权限：1-全部 2-本部门 3-本部门及下级 4-仅本人 5-指定商户 */
  dataScope?: number
  status: number
  sortOrder: number
  /** 乐观锁版本号：保存菜单权限时原样带回，防止两人的全量替换互相覆盖 */
  version?: number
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

/**
 * 登录日志（对齐 LoginLogVO）
 */
export interface LoginLog {
  id: string
  identityId?: string | null
  userId?: string | null
  username?: string | null
  userType?: number | null
  loginType?: string | null
  /** 终端类型 code（见 TerminalType） */
  clientType?: string | null
  success: boolean
  failReason?: string | null
  ip?: string | null
  userAgent?: string | null
  loginTime?: string
}

/**
 * 操作日志（对齐 OperLogVO）
 */
export interface OperLog {
  id: string
  module?: string | null
  operation?: string | null
  method?: string | null
  requestMethod?: string | null
  requestUri?: string | null
  operatorId?: string | null
  /** 操作人类型：1-顾客 2-员工 */
  operatorType?: number | null
  operatorName?: string | null
  /** 所属商户ID（平台员工为 0，顾客为空） */
  merchantId?: string | null
  params?: string | null
  traceId?: string | null
  ip?: string | null
  /** 操作发生时间（非落库时间） */
  operTime?: string
  /** 1-成功 0-失败 */
  status?: number | null
  errorMsg?: string | null
  costTime?: number | null
  createTime?: string
}

/**
 * 在线用户（对齐 OnlineUserVO，一行 = 一个已登录设备）
 */
export interface OnlineUser {
  identityId: string
  userId?: string | null
  username?: string | null
  userType?: number | null
  deviceId: string
  deviceName?: string | null
  /** 终端类型 code（见 TerminalType） */
  clientType?: string | null
  os?: string | null
  browser?: string | null
  ip?: string | null
  userAgent?: string | null
  loginTime?: string
  lastActiveTime?: number | null
  online?: boolean
}

/**
 * MQ 补偿统计（对齐 CompensationStats）
 */
export interface CompensationStats {
  pending: number
  processing: number
  success: number
  failed: number
}

/**
 * MQ 补偿记录（对齐 CompensationRecordView；列表不返回 messageBody）
 */
export interface CompensationRecord {
  id: number
  serviceName?: string | null
  messageId: string
  topic: string
  tag?: string | null
  messageKey?: string | null
  retryCount: number
  maxRetryCount: number
  /** 0-待处理 1-处理中 2-成功 3-失败(需人工介入) */
  status: number
  delayMillis?: number | null
  errorMessage?: string | null
  nextRetryTime?: string | null
  createTime?: string | null
  updateTime?: string | null
  /** 仅详情接口返回 */
  messageBody?: string | null
}

/**
 * MQ 死信统计（对齐 DeadLetterStats）
 */
export interface DeadLetterStats {
  pending: number
  replayed: number
  replayFailed: number
  ignored: number
}

/**
 * MQ 死信记录（对齐 DeadLetterView；列表不返回 payload / headersJson / errorStackTrace）
 */
export interface DeadLetterRecord {
  id: number
  serviceName?: string | null
  messageId: string
  topic: string
  tag?: string | null
  messageKey?: string | null
  consumerGroup: string
  finalRetryCount: number
  /** 0-待处理 1-重放成功 2-重放失败 3-已忽略 */
  status: number
  errorMessage?: string | null
  deadAt?: string | null
  replayedAt?: string | null
  replayBy?: string | null
  createTime?: string | null
  updateTime?: string | null
  /** 仅详情接口返回 */
  payload?: string | null
  /** 仅详情接口返回 */
  headersJson?: string | null
  /** 仅详情接口返回 */
  errorStackTrace?: string | null
}

/**
 * 商户（对齐 MerchantVO）
 */
export interface Merchant {
  id: string
  merchantName: string
  merchantCode: string
  logo?: string | null
  banner?: string | null
  description?: string | null
  contactName?: string | null
  contactPhone?: string | null
  status: number
  /** 乐观锁版本号：编辑时原样回传，服务端据此判断打开表单后有没有人改过 */
  version?: number
}

/**
 * 员工批量导入结果（对齐 ImportEmployeesResult）
 */
export interface ImportEmployeesResult {
  total: number
  successCount: number
  failedCount: number
  failures: Array<{ row: number; username?: string | null; reason: string }>
}

/**
 * 消息（对齐 MessageVO，公告 + 站内信共用）
 */
export interface Message {
  id: string
  /** 1-公告 2-站内信 */
  messageKind: number
  /** 1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他 */
  category: number
  /** 1-运营发送 2-系统产生 */
  sourceType: number
  title: string
  /** 1-顾客 2-员工 */
  targetUserType: number
  /** 发送方商户ID（0=平台） */
  senderMerchantId?: string
  senderId?: string
  senderName?: string
  /** 1-全体 2-指定角色 3-指定商户 4-指定人员 5-本店关注者 */
  audienceType: number
  /** 受众取值（角色 code / 商户 ID 列表） */
  audienceValue?: string[] | null
  /** 1-仅查看 2-跳转 3-需确认 */
  actionType: number
  linkUrl?: string
  bizType?: string
  bizId?: string
  /** 0-草稿 1-已发布 2-已撤回 */
  status: number
  /** 1-置顶 0-不置顶 */
  pinned: number
  publishTime?: string
  expireTime?: string
  createTime?: string
  /** 当前用户是否已读（用户端返回；管理端为 null） */
  read?: boolean
}

/**
 * 消息详情（比列表多正文）
 */
export interface MessageDetail extends Message {
  content: string
}

/**
 * 未读消息计数（顶栏铃铛）
 */
export interface UnreadCount {
  total: number
  notice: number
  message: number
}

/**
 * 秒杀活动（对齐 SeckillActivityVO）
 */
export interface SeckillActivity {
  id: string
  /** 所属商户ID：0 表示平台 */
  merchantId?: string
  productId: string
  startTime: string
  endTime: string
  /** 活动配置库存 */
  stock: number
  /** Redis 实时剩余库存（活动未预热时为 0） */
  remainingStock?: number
  limitPerUser: number
  seckillPrice: number
  createTime?: string
  updateTime?: string
  /** 乐观锁版本号：编辑时原样回传，服务端据此判断打开表单后有没有人改过 */
  version?: number
}

/**
 * 商品（对齐 ProductVO）
 */
export interface Product {
  id: string
  /** 所属商户ID */
  merchantId?: string
  productName: string
  description?: string
  price: number
  stock: number
  /** 1-上架 0-下架 -1-已删除 */
  status: number
  seckill?: boolean
  seckillStartTime?: string | null
  seckillEndTime?: string | null
  /** 乐观锁版本号：编辑时原样回传，服务端据此判断打开表单后有没有人改过 */
  version?: number
}

/**
 * 订单（对齐 OrderVO）
 */
export interface Order {
  id: string
  orderNo: string
  /** 所属商户ID：0 表示平台 */
  merchantId?: string
  userId: string
  productId: string
  /** 商品名称（下单时快照，商品改名后仍显示当时名称） */
  productName?: string | null
  /** 成交单价（下单时快照：普通=商品价，秒杀=秒杀价） */
  productPrice?: number | null
  quantity: number
  amount: number
  /** NORMAL-普通订单，SECKILL-秒杀订单 */
  orderType: string
  activityId?: string | null
  receiverName?: string | null
  receiverPhone?: string | null
  province?: string | null
  city?: string | null
  district?: string | null
  detailAddress?: string | null
  zipCode?: string | null
  payExpireTime?: string | null
  /** 0-待支付 1-已支付 2-已发货 3-已完成 4-已取消 */
  status: number
  createTime?: string
  updateTime?: string
}
