package com.youyu.common.constant;

/**
 * 基础国际化键值常量类
 * 用于统一管理国际化消息的key，便于复用和维护
 */
public class BaseI18nKey {

    // ==================== Message 相关 ====================
    /** 操作成功 */
    public static final String MESSAGE_SUCCESS = "message.success";
    
    /** 操作失败 */
    public static final String MESSAGE_ERROR = "message.error";

    // ==================== 通用错误消息 ====================
    /** 资源未找到 */
    public static final String COMMON_NOT_FOUND = "common.not.found";
    
    /** 参数无效 */
    public static final String COMMON_INVALID_PARAM = "common.invalid.param";
    
    /** 服务器内部错误 */
    public static final String COMMON_SERVER_ERROR = "common.server.error";

    /** 服务暂不可用（下游实例不可达，网关 503） */
    public static final String COMMON_SERVICE_UNAVAILABLE = "common.service.unavailable";

    /** 请求超时（下游响应超时，网关 504） */
    public static final String COMMON_GATEWAY_TIMEOUT = "common.gateway.timeout";

    /** 请求方法不支持（如用 GET 访问只接受 POST 的端点） */
    public static final String COMMON_METHOD_NOT_ALLOWED = "common.method.not.allowed";

    /** 请求内容类型不支持（如端点要求 multipart/json，客户端传了别的） */
    public static final String COMMON_MEDIA_TYPE_NOT_SUPPORTED = "common.media.type.not.supported";

    /** 上传文件超过大小限制（413） */
    public static final String COMMON_UPLOAD_TOO_LARGE = "common.upload.too.large";

    /** 并发更新冲突：数据在本次提交前已被他人修改，需要刷新后重试 */
    public static final String COMMON_CONCURRENT_CONFLICT = "common.concurrent.conflict";

    /** 库存不足（通用兜底文案，具体业务用 withKey 覆盖） */
    public static final String COMMON_STOCK_INSUFFICIENT = "common.stock.insufficient";

    /** 当前状态不允许该操作（通用兜底文案，具体业务用 withKey 覆盖） */
    public static final String COMMON_STATE_NOT_ALLOWED = "common.state.not.allowed";

    /** 资源已存在（通用兜底文案，具体业务用 withKey 覆盖） */
    public static final String COMMON_RESOURCE_ALREADY_EXISTS = "common.resource.already.exists";

    // ==================== Sentinel 限流降级相关 ====================
    /** 请求被限流 */
    public static final String SENTINEL_FLOW_CONTROL = "sentinel.flow.control";
    
    /** 服务已降级 */
    public static final String SENTINEL_DEGRADE = "sentinel.degrade";
    
    /** 热点参数限流 */
    public static final String SENTINEL_PARAM_FLOW = "sentinel.param.flow";
    
    /** 系统保护触发 */
    public static final String SENTINEL_SYSTEM_BLOCK = "sentinel.system.block";
    
    /** 授权规则不通过 */
    public static final String SENTINEL_AUTHORITY_DENIED = "sentinel.authority.denied";

    // ==================== 业务异常相关（可扩展）====================
    /** 业务异常 */
    public static final String BUSINESS_EXCEPTION = "business.exception";
    
    /** 数据验证失败 */
    public static final String VALIDATION_FAILED = "validation.failed";
    
    /** 权限不足 */
    public static final String PERMISSION_DENIED = "permission.denied";

    /** 仅平台员工可操作（总台跨商户入口的兜底校验） */
    public static final String PLATFORM_STAFF_ONLY = "platform.staff.only";
    
    /** 未登录 */
    public static final String NOT_LOGGED_IN = "not.logged.in";

    // ==================== 认证相关（framework / gateway 共用） ====================
    /** 操作过于频繁，请稍后重试（防抖） */
    public static final String ANTI_SHAKE_LIMIT = "anti.shake.limit";
    public static final String AUTH_TOKEN_INVALID = "auth.token.invalid";

    /** Access Token 过期（预期内续期，前端静默刷新） */
    public static final String AUTH_ACCESS_TOKEN_EXPIRED = "auth.access.token.expired";

    /** Refresh Token 过期（长期会话结束，前端清会话跳登录） */
    public static final String AUTH_REFRESH_TOKEN_EXPIRED = "auth.refresh.token.expired";

    /** Token 缺失（未登录） */
    public static final String AUTH_TOKEN_REQUIRED = "auth.token.required";
    
    /** 权限不足 */
    public static final String AUTH_PERMISSION_DENIED = "auth.permission.denied";

    // ==================== 网关验签（gateway 专用） ====================
    /** 应用标识无效 */
    public static final String GATEWAY_SIGN_APP_ID_INVALID = "gateway.sign.appid.invalid";

    /** 请求已过期（时间戳超出允许窗口） */
    public static final String GATEWAY_SIGN_EXPIRED = "gateway.sign.expired";

    /** 缺少请求体摘要 */
    public static final String GATEWAY_SIGN_DIGEST_MISSING = "gateway.sign.digest.missing";

    /** 签名校验失败 */
    public static final String GATEWAY_SIGN_INVALID = "gateway.sign.invalid";

    /** 重复请求（nonce 已被使用） */
    public static final String GATEWAY_SIGN_DUPLICATE = "gateway.sign.duplicate";

    /** 缺少签名请求头 */
    public static final String GATEWAY_SIGN_HEADERS_MISSING = "gateway.sign.headers.missing";

    /** nonce 格式不合法 */
    public static final String GATEWAY_SIGN_NONCE_INVALID = "gateway.sign.nonce.invalid";

    /** 时间戳格式不合法 */
    public static final String GATEWAY_SIGN_TIMESTAMP_INVALID = "gateway.sign.timestamp.invalid";

    /** 防重放存储不可用 */
    public static final String GATEWAY_SIGN_NONCE_UNAVAILABLE = "gateway.sign.nonce.unavailable";

    /** 设备未登录或已被踢下线 */
    public static final String AUTH_DEVICE_OFFLINE = "auth.device.offline";

    /** 必须先修改密码（首次登录 / 管理员重置后） */
    public static final String AUTH_PASSWORD_CHANGE_REQUIRED = "auth.password.change.required";

    /** 您的操作过于频繁，请稍后再试！ */
    public static final String REQUEST_TOO_FAST = "request.too.fast";

    /** 您今天的操作次数已超过限制，请明天再来！ */
    public static final String DAILY_REQUEST_TOO_MANY = "request.daily.too.many";

    /** 请求摘要校验失败 */
    public static final String DIGEST_MISMATCH = "digest.mismatch";

    /** 缺少请求摘要头 */
    public static final String DIGEST_REQUIRED = "digest.required";

    // ==================== 用户字段 ====================
    /** 密码不能为空 */
    public static final String USER_PASSWORD_REQUIRED = "user.password.required";

    // ==================== 参数与校验 ====================
    /** 无效的用户类型 */
    public static final String USER_TYPE_INVALID = "user.type.invalid";
    /** 密码长度不合法 */
    public static final String PASSWORD_LENGTH_INVALID = "password.length.invalid";
    /** 密码不能包含空白字符 */
    public static final String PASSWORD_WHITESPACE_FORBIDDEN = "password.whitespace.forbidden";
    /** 密码复杂度不足 */
    public static final String PASSWORD_COMPLEXITY_INSUFFICIENT = "password.complexity.insufficient";
    /** 区间起点必须早于终点 */
    public static final String RANGE_START_BEFORE_END = "range.start.before.end";
    /** 自定义区间必须同时提供起止时间 */
    public static final String RANGE_CUSTOM_REQUIRES_BOUNDS = "range.custom.requires.bounds";
    /** 语义型区间不应同时携带起止时间 */
    public static final String RANGE_ABSOLUTE_CONFLICTS_WITH_TYPE = "range.absolute.conflicts.with.type";
    /** 查询跨度超过上限 */
    public static final String RANGE_SPAN_EXCEEDED = "range.span.exceeded";

    // ==================== 文件导出 ====================
    /** 导出行数超限 */
    public static final String EXPORT_LIMIT_EXCEEDED = "export.limit.exceeded";

    // ==================== 幂等 ====================
    /** 幂等场景标识不能为空 */
    public static final String IDEMPOTENT_SCENE_REQUIRED = "idempotent.scene.required";
    /** 幂等场景标识不合法 */
    public static final String IDEMPOTENT_SCENE_INVALID = "idempotent.scene.invalid";
    /** 缺少幂等 token */
    public static final String IDEMPOTENT_TOKEN_MISSING = "idempotent.token.missing";
    /** 请勿重复提交 */
    public static final String IDEMPOTENT_DUPLICATE_SUBMIT = "idempotent.duplicate.submit";
    /** 操作过快 */
    public static final String IDEMPOTENT_TOO_FAST = "idempotent.too.fast";

    // ==================== MQ 补偿 ====================
    /** 仅平台员工可操作 MQ 补偿 */
    public static final String MQ_COMPENSATION_PLATFORM_ONLY = "mq.compensation.platform.only";
    /** 补偿记录ID不能为空 */
    public static final String MQ_COMPENSATION_ID_REQUIRED = "mq.compensation.id.required";
    /** 补偿记录不存在 */
    public static final String MQ_COMPENSATION_NOT_FOUND = "mq.compensation.not.found";
    /** 非法表名 */
    public static final String DEAD_LETTER_TABLE_INVALID = "deadletter.table.invalid";
    /** 仅平台员工可操作 MQ 死信 */
    public static final String DEAD_LETTER_PLATFORM_ONLY = "deadletter.platform.only";
    /** 死信记录ID不能为空 */
    public static final String DEAD_LETTER_ID_REQUIRED = "deadletter.id.required";
    /** 死信记录不存在 */
    public static final String DEAD_LETTER_NOT_FOUND = "deadletter.not.found";

    // ==================== 数据权限 ====================
    /** 数据不属于当前商户 */
    public static final String DATA_NOT_BELONG_TO_MERCHANT = "data.not.belong.to.merchant";

    // ==================== SQL 安全 ====================
    /** 排序字段为空 */
    public static final String SQL_SORT_FIELD_REQUIRED = "sql.sort.field.required";
    /** 排序字段格式非法: {0} */
    public static final String SQL_SORT_FIELD_INVALID = "sql.sort.field.invalid";
    /** 排序方向非法: {0} */
    public static final String SQL_SORT_DIRECTION_INVALID = "sql.sort.direction.invalid";
    /** 排序字段不在白名单内: {0} */
    public static final String SQL_SORT_FIELD_NOT_ALLOWED = "sql.sort.field.not.allowed";
    /** SQL 标识符为空 */
    public static final String SQL_IDENTIFIER_REQUIRED = "sql.identifier.required";
    /** SQL 标识符含非法字符: {0} */
    public static final String SQL_IDENTIFIER_INVALID = "sql.identifier.invalid";
    /** 取值不在白名单内: {0} */
    public static final String SQL_VALUE_NOT_ALLOWED = "sql.value.not.allowed";

    // ==================== 校验位 ====================
    /** 输入字符串不能为空 */
    public static final String CHECK_DIGIT_INPUT_REQUIRED = "check.digit.input.required";
    /** 字符串校验失败: {0} */
    public static final String CHECK_DIGIT_INVALID = "check.digit.invalid";

    // ==================== 注解校验器 ====================
    /** @EnumSet 注解配置无效，valueFrom 属性值无效 */
    public static final String VALIDATOR_ENUMSET_VALUE_FROM_INVALID = "validator.enumset.valueFrom.invalid";
    /** @EnumSet 注解配置无效，指定枚举类必须实现 ValueEnum 接口 */
    public static final String VALIDATOR_ENUMSET_NOT_VALUE_ENUM = "validator.enumset.not.value.enum";
    /** @EnumSet 不支持校验该参数类型 */
    public static final String VALIDATOR_ENUMSET_TYPE_UNSUPPORTED = "validator.enumset.type.unsupported";
    /** @IntSet 注解定义有误，不能出现重复的枚举值 */
    public static final String VALIDATOR_INTSET_DUPLICATE = "validator.intset.duplicate";

    // ==================== 防抖注解 ====================
    /** @AntiShake.intervalMs 必须大于 0，当前值：{0} */
    public static final String ANTISHAKE_INTERVAL_INVALID = "antishake.interval.invalid";
    /** @AntiShake 必须指定 keyExpression 或设置 useAutoKey=true */
    public static final String ANTISHAKE_KEY_REQUIRED = "antishake.key.required";
    /** SpEL 表达式结果为空：{0} */
    public static final String ANTISHAKE_SPEL_EMPTY = "antishake.spel.empty";
    /** @AntiShake 生成的 key 片段为空 */
    public static final String ANTISHAKE_KEY_FRAGMENT_EMPTY = "antishake.key.fragment.empty";

    // ==================== 文件导出注解 ====================
    /** @Export.value() 不能为空 */
    public static final String EXPORT_VALUE_REQUIRED = "export.value.required";

    }