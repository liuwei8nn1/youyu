package com.youyu.common.exception;

/**
 * 失败的责任归属：决定 HTTP 协议、决定归谁修、决定进哪个监控面板。
 * <p>
 * 这是全仓库唯一的判定轴 —— 「该回 4xx 还是 200」不再由某一个字符串业务码猜测，而是由异常类型决定：
 * <table border="1">
 *   <caption>Fault → HTTP 映射</caption>
 *   <tr><th>Fault</th><th>HTTP</th><th>语义</th></tr>
 *   <tr><td>{@link #CLIENT}</td><td>400</td><td>调用方违约：入参、格式、契约。4xx 面板 = 契约违约率</td></tr>
 *   <tr><td>{@link #UNAUTHORIZED}</td><td>401</td><td>未认证：没有 token、token 无效、凭据不对</td></tr>
 *   <tr><td>{@link #FORBIDDEN}</td><td>403</td><td>已认证但无权限：权限码不够、跨商户越界</td></tr>
 *   <tr><td>{@link #RATE_LIMIT}</td><td>429</td><td>限流、防抖</td></tr>
 *   <tr><td>{@link #BUSINESS}</td><td>200 + 业务码</td><td>业务规则拒绝（库存不足、状态不允许、并发冲突），属正常运转</td></tr>
 *   <tr><td>{@link #SERVER}</td><td>500</td><td>未预期异常、编程错误</td></tr>
 * </table>
 * <p>
 * <b>401 / 403 为什么是两个值</b>：它们修法完全不同（401 = 去登录 / 刷新 token，403 = 找管理员要权限），
 * 4xx 面板上也要分开看。合并成 {@code AUTH} 一个值时，出口还得再 {@code instanceof} 判一次异常类，
 * 等于把「HTTP 谁定」拆成两个真相 —— 这正是本枚举要消灭的东西。
 * <p>
 * <b>新增 HTTP 状态怎么办</b>：不用扩 {@link Fault}，在码表那一行声明
 * {@link ErrorCode#httpStatus()}（协议级码 413 / 405 / 415 / 503 / 504 就是这么来的）。
 * {@code Fault} 只回答「谁该修」，状态是「这次回什么协议」——两个问题，别混在一个枚举里。
 * <p>
 * 刻意<b>不</b>提供「按业务码字符串映射」的入口：同一个码在不同服务语义漂移，是上一版
 * {@code protocolStatusOf(String)} 白名单难维护的根因。
 */
public enum Fault {

    /** 调用方违约：参数不合法、请求体畸形、契约不匹配 */
    CLIENT(400),

    /** 未认证：缺 token、token 无效、凭据不对 */
    UNAUTHORIZED(401),

    /** 已认证但无权限：权限不足、越界访问 */
    FORBIDDEN(403),

    /** 限流 / 防抖 */
    RATE_LIMIT(429),

    /** 业务规则拒绝：服务端状态不满足，属业务正常运转（HTTP 200 + 业务码） */
    BUSINESS(200),

    /** 服务端故障：未预期异常、编程错误 */
    SERVER(500);

    private final int httpStatus;

    Fault(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    /** 该责任归属对应的 HTTP 状态，出口唯一取值处 */
    public int httpStatus() {
        return httpStatus;
    }
}