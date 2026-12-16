package com.youyu.common.exception;

import com.youyu.common.constant.BaseI18nKey;

/**
 * 通用错误码表：跨服务、无业务语义的那批码。
 * <p>
 * 这里只放「任何服务都会用到」的码。业务域的码（商品不存在、库存不足、活动已结束……）
 * 属于各自的 {@code *-api}，实现同一个 {@link ErrorCode} 接口，不放这里 ——
 * common 依赖不到各服务的文案 key，硬塞进来只会把 key 复制一份。
 * <p>
 * <b>这是通用码表</b>：每个值都带一个兜底文案，调用方需要更贴切的提示时用
 * {@code withKey(code, key)} 覆盖，而不是再造一个同码枚举。
 * <p>
 * 码分两类：<b>协议级</b>（400 / 401 / 403 / 404 / 405 / 413 / 415 / 429 / 500 / 503 / 504，码值即 HTTP 状态）
 * 与<b>业务级</b>（400001 / 400002 / 401002 / 401003 / 404001 / 403003 / 409001 / 409002 / 409003 / 409004，HTTP 200 + 业务码，
 * 其中 400002 保持 400 见其注释）。
 * 同一个 code 只对应一种 HTTP 状态：协议级 404 是「路由/资源路径不存在」（真实 404），
 * 业务级 404001 是「业务上查不到这条资源」（200 + 业务码），二者不共用码值。
 * 协议级那批由 {@link #ofHttpStatus(int)} 给出口层用，业务代码不该直接碰。
 * <p>
 * <b>复用口径</b>：跨服务同语义的失败共用一个码，具体提示用 {@code withKey(code, key)} 覆盖文案 ——
 * 「数据不存在」= {@link #RESOURCE_NOT_FOUND}、「当前状态不允许」= {@link #STATE_NOT_ALLOWED}、
 * 「库存不足」= {@link #STOCK_INSUFFICIENT}、「已存在 / 重复提交」= {@link #RESOURCE_ALREADY_EXISTS}。
 * 只有真正带域语义、前端要单独分支的失败才在各自 {@code XxxErrorCode} 里建专属码，
 * 不追求「一错一码」。
 * <p>
 * <b>码段约定</b>：6 位业务码 = 3 位语义类别（400 规则不满足 / 404 不存在 / 409 冲突与状态 / 403 禁止 / …）
 * + 3 位序号。通用码序号 001..099；域专属码按服务分百位段：1xx user、2xx basics、3xx product、
 * 4xx order、5xx seckill、6xx ai（例如 {@code 409401} = order 域的状态冲突码）。
 * <p>
 * 这里是所有码值的唯一来源（{@code Result} 只保留 {@code SUCCESS}）。
 */
public enum GenericErrorCode implements ErrorCode {

    /** 入参不合法，HTTP 400 */
    PARAM_INVALID("400", BaseI18nKey.COMMON_INVALID_PARAM, Fault.CLIENT),

    /**
     * 入参唯一键已被占用（用户名 / 手机号 / 员工编码 / 角色编码已存在），HTTP 400。
     * <p>
     * 与业务级 {@link #RESOURCE_ALREADY_EXISTS}（409004，HTTP 200）语义相同、fault 不同：
     * 这里是 ClientFault 契约（建档/注册前检查入参唯一性，属于 4xx 契约违约），
     * 必须由 {@link ClientFaultException} 抛出，文案用 {@code withKey} 带各域自己的 key。
     */
    PARAM_ALREADY_EXISTS("400002", BaseI18nKey.COMMON_RESOURCE_ALREADY_EXISTS, Fault.CLIENT),

    /** 业务规则不满足的兜底，HTTP 200 + 400001 */
    BUSINESS_FAILED("400001", BaseI18nKey.MESSAGE_ERROR, Fault.BUSINESS),

    /** 未登录 / 凭据无效，HTTP 401 */
    UNAUTHORIZED("401001", BaseI18nKey.NOT_LOGGED_IN, Fault.UNAUTHORIZED),

    /** Access Token 过期：预期内续期，HTTP 200 + 401002 */
    ACCESS_TOKEN_EXPIRED("401002", BaseI18nKey.AUTH_ACCESS_TOKEN_EXPIRED, Fault.BUSINESS),

    /** Refresh Token 过期：长期会话结束，HTTP 200 + 401003 */
    REFRESH_TOKEN_EXPIRED("401003", BaseI18nKey.AUTH_REFRESH_TOKEN_EXPIRED, Fault.BUSINESS),

    /** 禁止访问，HTTP 403 */
    FORBIDDEN("403001", BaseI18nKey.PERMISSION_DENIED, Fault.FORBIDDEN),

    /** 权限不足，HTTP 403 */
    PERMISSION_DENIED("403002", BaseI18nKey.PERMISSION_DENIED, Fault.FORBIDDEN),

    /** 必须先修改密码：HTTP 200 + 403003，前端据此只跳改密页 */
    MUST_CHANGE_PASSWORD("403003", BaseI18nKey.AUTH_PASSWORD_CHANGE_REQUIRED, Fault.BUSINESS),

    /**
     * 协议级 404：请求的路径/资源不存在（路由打错、静态资源缺失）。HTTP 404 —— 出口层
     * （{@code GlobalExceptionHandler#handleNotFound} / 网关兜底）按协议状态渲染。
     * <p>
     * 业务代码「查不到某条记录」不要用它：那是业务拒绝（HTTP 200 + {@link #RESOURCE_NOT_FOUND}），
     * 同一个码不能既回 200 又回 404。
     */
    NOT_FOUND("404", BaseI18nKey.COMMON_NOT_FOUND, Fault.CLIENT, 404),

    /**
     * 业务级「资源不存在」：查不到记录/链接已失效等，HTTP 200 + 404001。
     * <p>
     * 与协议级 {@link #NOT_FOUND}（真实 404）分开，前端按码分支时能把「路由打错」和
     * 「业务数据没了」区分开。
     */
    RESOURCE_NOT_FOUND("404001", BaseI18nKey.COMMON_NOT_FOUND, Fault.BUSINESS),

    /** 并发更新冲突，HTTP 200 + 409001 */
    CONFLICT("409001", BaseI18nKey.COMMON_CONCURRENT_CONFLICT, Fault.BUSINESS),

    /** 库存不足（商品 / 秒杀等多域共用），HTTP 200 + 409002；具体文案用 {@code withKey} 给 */
    STOCK_INSUFFICIENT("409002", BaseI18nKey.COMMON_STOCK_INSUFFICIENT, Fault.BUSINESS),

    /** 当前状态不允许该操作（状态机前置状态不满足），HTTP 200 + 409003；具体文案用 {@code withKey} 给 */
    STATE_NOT_ALLOWED("409003", BaseI18nKey.COMMON_STATE_NOT_ALLOWED, Fault.BUSINESS),

    /** 资源已存在（唯一键 / 编码重复、幂等重复提交），HTTP 200 + 409004；具体文案用 {@code withKey} 给 */
    RESOURCE_ALREADY_EXISTS("409004", BaseI18nKey.COMMON_RESOURCE_ALREADY_EXISTS, Fault.BUSINESS),

    /** 限流 / 防抖，HTTP 429 */
    TOO_MANY_REQUESTS("429", BaseI18nKey.REQUEST_TOO_FAST, Fault.RATE_LIMIT),

    /** 未预期异常兜底，HTTP 500 */
    INTERNAL_ERROR("500", BaseI18nKey.COMMON_SERVER_ERROR, Fault.SERVER),

    /** 请求方法不支持，HTTP 405（协议级，Spring MVC 映射） */
    METHOD_NOT_ALLOWED("405", BaseI18nKey.COMMON_METHOD_NOT_ALLOWED, Fault.CLIENT, 405),

    /** 上传体积超限，HTTP 413（协议级） */
    PAYLOAD_TOO_LARGE("413", BaseI18nKey.COMMON_UPLOAD_TOO_LARGE, Fault.CLIENT, 413),

    /** 内容类型不支持，HTTP 415（协议级） */
    UNSUPPORTED_MEDIA_TYPE("415", BaseI18nKey.COMMON_MEDIA_TYPE_NOT_SUPPORTED, Fault.CLIENT, 415),

    /** 依赖不可用，HTTP 503（协议级：网关连不上下游、实例摘除中） */
    SERVICE_UNAVAILABLE("503", BaseI18nKey.COMMON_SERVICE_UNAVAILABLE, Fault.SERVER, 503),

    /** 依赖超时，HTTP 504（协议级：网关等下游超时） */
    GATEWAY_TIMEOUT("504", BaseI18nKey.COMMON_GATEWAY_TIMEOUT, Fault.SERVER, 504),
    ;

    private final String code;
    private final String msgKey;
    private final Fault fault;
    private final int httpStatus;

    GenericErrorCode(String code, String msgKey, Fault fault) {
        this(code, msgKey, fault, fault.httpStatus());
    }

    /** 协议级码：责任归属相同，但 HTTP 状态不同（413 / 405 / 503 …） */
    GenericErrorCode(String code, String msgKey, Fault fault, int httpStatus) {
        this.code = code;
        this.msgKey = msgKey;
        this.fault = fault;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String msgKey() {
        return msgKey;
    }

    @Override
    public Fault fault() {
        return fault;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }

    /**
     * 协议级状态 → 码表项；出口层（{@code GlobalExceptionHandler} / 网关）用它把
     * Spring、Servlet、Reactor 抛出来的 HTTP 状态换算成响应体里的码与文案。
     * <p>
     * 返回 {@code null} 表示这个状态没有在码表里建模（例如 422、502）。调用方可以按
     * 「码 = 状态字符串」兜底 —— 那是唯一允许的例外：把协议状态原样镜像给调用方，
     * 不发明业务含义，也不代表业务代码可以自己给码。
     */
    public static ErrorCode ofHttpStatus(int status) {
        return switch (status) {
            case 400 -> PARAM_INVALID;
            case 401 -> UNAUTHORIZED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 429 -> TOO_MANY_REQUESTS;
            case 500 -> INTERNAL_ERROR;
            case 503 -> SERVICE_UNAVAILABLE;
            case 504 -> GATEWAY_TIMEOUT;
            default -> null;
        };
    }
}