package com.youyu.common.exception;

/**
 * 失败的责任归属：决定 HTTP 协议、决定归谁修、决定进哪个监控面板。
 * <p>
 * 这是全仓库唯一的判定轴 —— 「该回 4xx 还是 200」不再由某一个字符串业务码猜测，而是由异常类型决定：
 * <table border="1">
 *   <caption>Fault → HTTP 映射</caption>
 *   <tr><th>Fault</th><th>HTTP</th><th>语义</th></tr>
 *   <tr><td>{@link #CLIENT}</td><td>4xx</td><td>调用方违约：入参、格式、契约。4xx 面板 = 契约违约率</td></tr>
 *   <tr><td>{@link #AUTH}</td><td>401 / 403</td><td>未认证 / 无权限</td></tr>
 *   <tr><td>{@link #RATE_LIMIT}</td><td>429</td><td>限流、防抖</td></tr>
 *   <tr><td>{@link #BUSINESS}</td><td>200 + 业务码</td><td>业务规则拒绝（库存不足、状态不允许、并发冲突），属正常运转</td></tr>
 *   <tr><td>{@link #SERVER}</td><td>500</td><td>未预期异常、编程错误</td></tr>
 * </table>
 * <p>
 * 刻意<b>不</b>提供「按业务码字符串映射」的入口：同一个码在不同服务语义漂移，是上一版
 * {@code protocolStatusOf(String)} 白名单难维护的根因。
 */
public enum Fault {

    /** 调用方违约：参数不合法、请求体畸形、契约不匹配 */
    CLIENT,

    /** 未认证 / 无权限 */
    AUTH,

    /** 限流 / 防抖 */
    RATE_LIMIT,

    /** 业务规则拒绝：服务端状态不满足，属业务正常运转 */
    BUSINESS,

    /** 服务端故障：未预期异常、编程错误 */
    SERVER
}
