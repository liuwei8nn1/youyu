package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 一次失败的结构化描述：责任归属 + 业务码 + 文案 key。
 * <p>
 * <b>只带 key，不带已解析文案。</b>文案在 {@code GlobalExceptionHandler} 出口解析一次 ——
 * 这样日志里是 key（可 grep、可聚合、可做指标维度），MQ / 定时任务 / 异步线程里抛出的异常
 * 也不会在错误的 {@code Locale} 下被提前翻译。
 * <p>
 * 这是上一版的核心缺陷修正：{@code String msgCode} 同时承担「key」和「已解析文本」两种语义，
 * 于是每一层都要猜（{@code KEY_LIKE} 正则、{@code startsWith("@")}、{@code resolved.equals(key)}），
 * 猜错就静默降级。现在类型上区分开了，不需要再猜。
 *
 * @param fault  责任归属，决定 HTTP 协议
 * @param code   业务码（响应体的 {@code code}），给前端分支用
 * @param msgKey 国际化 key，出口处解析；解析不到返回 key 本身并上报 {@code youyu.i18n.missing}
 * @param args   文案参数，{@code {0}} / {1} 占位符
 * @param ext    附加数据（如 429 的 {@code retryAfterSeconds}），可空
 */
public record ErrorSpec(Fault fault, String code, String msgKey, Object[] args, Object ext) {

    public static ErrorSpec of(Fault fault, String code, String msgKey, Object... args) {
        return new ErrorSpec(fault, code, msgKey, args, null);
    }

    public static ErrorSpec business(String msgKey, Object... args) {
        return of(Fault.BUSINESS, Result.BUSINESS_ERROR, msgKey, args);
    }

    /** 附加前端需要的结构化数据；同一个 spec 只应设置一次 */
    public ErrorSpec withExt(Object ext) {
        return new ErrorSpec(fault, code, msgKey, args, ext);
    }
}
