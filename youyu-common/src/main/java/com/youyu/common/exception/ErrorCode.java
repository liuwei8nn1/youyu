package com.youyu.common.exception;

/**
 * 错误码表的一行：业务码 + 文案 key + 责任归属。
 * <p>
 * 这张表存在的原因只有一个：<b>让「给一个码」变成可选集合，而不是随手写字符串</b>。
 * 以前 {@code ofCode("400001", key)} 可以把任何码写进响应体，前端拿到的是没人认识的数字；
 * 现在码只能从枚举里取，编译期就挡住了。
 * <p>
 * 三个字段各管一件事，不要互相兼职：
 * <ul>
 *   <li>{@link #code()} —— 响应体的 {@code code}，前端按它分支；<b>不是 HTTP 状态</b>；</li>
 *   <li>{@link #msgKey()} —— 国际化 key，出口解析一次；查不到就返回 key 本身（可见、不静默）；</li>
 *   <li>{@link #fault()} —— 责任归属，决定 HTTP 状态、日志级别、指标分类。</li>
 * </ul>
 * <p>
 * <b>一个码只对应一种文案</b>：同一个码在不同上下文需要不同提示时，用
 * {@code XxxException.withKey(errorCode, msgKey, args)} 覆盖文案，而不是再造一个同码的枚举值。
 * 同码多文案会让前端按码分支失准。
 *
 * @see GenericErrorCode 通用码表（P1 过渡期所有错误都用它）
 */
public interface ErrorCode {

    /** 响应体业务码，例如 {@code 400001}、{@code 409001}；不是 HTTP 状态码 */
    String code();

    /** 国际化 key，例如 {@code common.concurrent.conflict} */
    String msgKey();

    /** 责任归属，决定 HTTP 状态与可观测性分类 */
    Fault fault();

    /**
     * 该码对应的 HTTP 状态。
     * <p>
     * 默认跟随 {@link #fault()}；协议级码（405 / 413 / 415 / 503 / 504）在这里显式覆盖，
     * 因为它们和「调用方违约 / 服务端故障」是同一责任归属下的不同协议结果。
     * <p>
     * <b>这是状态声明的唯一位置</b>：新增一个要回特殊状态码的码，扩这里的一行，不用去动 {@link Fault}。
     */
    default int httpStatus() {
        return fault().httpStatus();
    }
}