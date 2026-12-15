package com.youyu.common.exception;

/**
 * 一次失败的结构化描述：责任归属 + 业务码 + 文案 key + 出口 HTTP 状态。
 * <p>
 * <b>只带 key，不带已解析文案。</b>文案在 {@code GlobalExceptionHandler} 出口解析一次 ——
 * 这样日志里是 key（可 grep、可聚合、可做指标维度），MQ / 定时任务 / 异步线程里抛出的异常
 * 也不会在错误的 {@code Locale} 下被提前翻译。
 * <p>
 * 构造入口只有两个，都要求先有 {@link ErrorCode}：码不能是随手写的字符串。
 * <ul>
 *   <li>{@link #of(ErrorCode, Object...)}：码和文案都来自码表；</li>
 *   <li>{@link #withKey(ErrorCode, String, Object...)}：码来自码表，文案用调用点的 key
 *       （同一个码在不同上下文需要不同提示时用）。</li>
 * </ul>
 *
 * @param fault      责任归属（谁该修），决定日志级别与指标分类
 * @param code       业务码（响应体的 {@code code}），给前端分支用
 * @param msgKey     国际化 key，出口处解析；解析不到返回 key 本身并上报 {@code youyu.i18n.missing}
 * @param args       文案参数，{@code {0}} / {@code {1}} 占位符
 * @param ext        附加数据（如 429 的 {@code retryAfterSeconds}），可空
 * @param httpStatus 出口要写的 HTTP 状态，来自 {@link ErrorCode#httpStatus()}（协议级码会覆盖 fault 的默认值）
 */
public record ErrorSpec(Fault fault, String code, String msgKey, Object[] args, Object ext, int httpStatus) {

    private static final java.util.regex.Pattern PURE_DIGITS = java.util.regex.Pattern.compile("\\d+");

    /**
     * 挡住「把业务码当 key 传」的写法：{@code of("401001", key)} 会静默绑定到
     * {@code of(String msgKey, Object... args)}，响应体变成 {@code message="401001"}。
     * 编译期拦不住，就在构造期拦一次，让它以编程错误（500 + 明确信息）暴露。
     */
    public ErrorSpec {
        if (msgKey == null || msgKey.isBlank()) {
            throw new IllegalArgumentException("msgKey 不能为空：异常只带 i18n key，不带译文");
        }
        if (PURE_DIGITS.matcher(msgKey).matches()) {
            throw new IllegalArgumentException("msgKey 不能是纯数字（" + msgKey + "）：码请走 ErrorCode，别当 key 传");
        }
    }

    /** 码与文案都来自错误码表 */
    public static ErrorSpec of(ErrorCode errorCode, Object... args) {
        return new ErrorSpec(errorCode.fault(), errorCode.code(), errorCode.msgKey(), args, null, errorCode.httpStatus());
    }

    /** 码来自错误码表，文案用调用点的 key（同码不同上下文的过渡写法） */
    public static ErrorSpec withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new ErrorSpec(errorCode.fault(), errorCode.code(), msgKey, args, null, errorCode.httpStatus());
    }

    /**
     * 带责任归属校验的构造：异常类只能抛属于自己 fault 的码。
     * <p>
     * 不校验会出现静默失配：{@code AuthFailException.of(ACCESS_TOKEN_EXPIRED)} 的码表 fault 是
     * {@code BUSINESS}、httpStatus 是 200，异常类说 401、实际回 200，4xx 面板就少一次且没有任何报错。
     * 这里当作编程错误直接抛 {@link IllegalArgumentException}（落兜底 500、带明确信息），第一时间暴露。
     */
    static ErrorSpec ofChecked(ErrorCode errorCode, Fault expectedFault, Object... args) {
        requireFault(errorCode, expectedFault);
        return of(errorCode, args);
    }

    /** 同 {@link #ofChecked}，文案用调用点的 key */
    static ErrorSpec withKeyChecked(ErrorCode errorCode, Fault expectedFault, String msgKey, Object... args) {
        requireFault(errorCode, expectedFault);
        return withKey(errorCode, msgKey, args);
    }

    private static void requireFault(ErrorCode errorCode, Fault expectedFault) {
        if (errorCode.fault() != expectedFault) {
            throw new IllegalArgumentException("错误码 " + errorCode.code() + "（" + errorCode + "）的 fault 是 "
                    + errorCode.fault() + "，不能由 " + expectedFault + " 类异常抛出");
        }
    }

    /** 附加前端需要的结构化数据；同一个 spec 只应设置一次 */
    public ErrorSpec withExt(Object ext) {
        return new ErrorSpec(fault, code, msgKey, args, ext, httpStatus);
    }
}