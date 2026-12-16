package com.youyu.common.exception;

import com.youyu.common.i18n.I18N;

import java.util.regex.Pattern;

/**
 * 一次失败的结构化描述：责任归属 + 业务码 + 已渲染文案 + 出口 HTTP 状态。
 * <p>
 * <b>文案在构造异常时就渲染完成</b>：本地码走 {@link ErrorCode#message(Object...)}（内部是
 * {@link I18N#resolve(String, Object...)}，含文案缺失上报）；下游 / 第三方返回的原文直接作为
 * {@code message} 传入。出口只负责把 {@code message} 写进响应，不再查字典、不再区分来源。
 * <p>
 * 本地异常的构造入口只有两个，都要求先有 {@link ErrorCode}：码不能是随手写的字符串。
 * <ul>
 *   <li>{@link #of(ErrorCode, Object...)}：码和文案都来自码表；</li>
 *   <li>{@link #withKey(ErrorCode, String, Object...)}：码来自码表，文案用调用点的 key
 *       （同一个码在不同上下文需要不同提示时用）。</li>
 * </ul>
 *
 * @param fault      责任归属（谁该修），决定日志级别与指标分类
 * @param code       业务码（响应体的 {@code code}），给前端分支用
 * @param message    已渲染的文案：本地译文或下游 / 第三方原文
 * @param ext        附加数据（如 429 的 {@code retryAfterSeconds}），可空
 * @param httpStatus 出口要写的 HTTP 状态，来自 {@link ErrorCode#httpStatus()}（协议级码会覆盖 fault 的默认值）
 */
public record ErrorSpec(Fault fault, String code, String message, Object ext, int httpStatus) {

    /** 纯数字 key 是把业务码当 key 传的典型写法，构造期直接拦下 */
    private static final Pattern PURE_DIGITS = Pattern.compile("\\d+");

    public ErrorSpec {
        if (fault == null) {
            throw new IllegalArgumentException("fault 不能为空");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message 不能为空：异常必须带可展示文案");
        }
    }

    /** 码与文案都来自错误码表，构造时按当前 Locale 渲染 */
    public static ErrorSpec of(ErrorCode errorCode, Object... args) {
        requireUsableKey(errorCode.msgKey());
        return new ErrorSpec(errorCode.fault(), errorCode.code(), errorCode.message(args),
                null, errorCode.httpStatus());
    }

    /** 码来自错误码表，文案用调用点的 key（同码不同上下文的过渡写法） */
    public static ErrorSpec withKey(ErrorCode errorCode, String msgKey, Object... args) {
        requireUsableKey(msgKey);
        return new ErrorSpec(errorCode.fault(), errorCode.code(), I18N.resolve(msgKey, args),
                null, errorCode.httpStatus());
    }

    /** key 不能为空、不能是纯数字：码请走 {@link ErrorCode}，别当 key 传 */
    private static void requireUsableKey(String msgKey) {
        if (msgKey == null || msgKey.isBlank()) {
            throw new IllegalArgumentException("msgKey 不能为空：异常只带 i18n key，不带译文");
        }
        if (PURE_DIGITS.matcher(msgKey).matches()) {
            throw new IllegalArgumentException("msgKey 不能是纯数字（" + msgKey + "）：码请走 ErrorCode，别当 key 传");
        }
    }

    /**
     * 远端 / 第三方失败：码、状态、文案都来自远端，不走本地码表。
     * 仅 {@link RemoteFaultException} 使用。
     */
    static ErrorSpec remote(Fault fault, String code, String message, Object ext, int httpStatus) {
        return new ErrorSpec(fault, code, message, ext, httpStatus);
    }

    /**
     * 带责任归属校验的构造：本地异常类只能抛属于自己 fault 的码。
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
        return new ErrorSpec(fault, code, message, ext, httpStatus);
    }
}
