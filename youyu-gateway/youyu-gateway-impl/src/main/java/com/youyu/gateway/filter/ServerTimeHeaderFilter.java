package com.youyu.gateway.filter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 响应头注入服务端时间（epoch 毫秒）。
 * <p>
 * <b>要解决的问题</b>：{@code YY-Timestamp} 有 60 秒时间窗，客户端系统时间不准会让
 * <b>所有</b>请求返回 {@code SIGN_ERROR}。典型场景：双系统共用的 RTC 被写成本地时间
 * （中国时区直接差 8 小时）、CMOS 电池失效、虚拟机从快照恢复、用户手工改过时间。
 * 这类问题在用户侧表现为"登录不上、所有操作都失败"，靠提示"检查本机时间"只能靠人自觉。
 * <p>
 * <b>为什么不用标准的 {@code Date} 头</b>：Netty 服务端（reactor-netty）不像 Tomcat
 * 那样自动补 {@code Date}，实测并不稳定；而且它只有秒级精度。这里显式输出毫秒时间戳，
 * 由前端算一次偏差并在签名时补上，无需求助额外接口。
 * <p>
 * <b>为什么不单开一个"取服务端时间"的接口</b>：那个接口本身也得先过验签
 * （否则就是公开端点，还能被用来探测），循环依赖；而每个响应都带时间头，
 * 前端在失败重试时顺手就能校正，成本为零。
 * <p>
 * <b>安全性</b>：服务端时间不是机密信息（HTTP 响应头本来就该有 Date），
 * 泄露它对攻击者没有额外收益 —— 篡改它只会让客户端签名失败。
 * <p>
 * <b>开销</b>：每请求一次 {@code System.currentTimeMillis()}（Linux/JDK 走 vDSO，
 * 无系统调用，约 20–30 ns）+ 一次 long→String（约 50 ns）+ 一次 header 写入。
 * 合计 &lt; 1 μs，而同一链路上 HMAC 验签约 20–80 μs、nonce 的 Redis 往返约
 * 200–800 μs、下游一次 DB 查询 1–5 ms —— 占比 &lt; 0.05%，不是需要优化的点。
 * <p>
 * <b>为什么不改成「只在验签失败时补」</b>：
 * <ul>
 *   <li>省下的量级不到千分之一，但把「预防」换成了「事后补救」——
 *       客户端偏差 30 秒时全量头已经静默校正了，只有失败时才补则要等偏差超过
 *       整个时间窗（默认 60 秒）才会第一次校正，期间该客户端<b>每个请求都失败一次</b>；</li>
 *   <li>时钟漂移是持续发生的（NTP 慢漂移、休眠唤醒、容器冷迁移都是常态），
 *       不是一次性事件，所以「失败一次就好」并不成立；</li>
 *   <li>失败路径本身更贵（写错误响应 + warn 日志），而前端还得依赖「失败后重签重试」
 *       这条更脆弱的路径 —— 重试 POST 本身就有语义风险。</li>
 * </ul>
 * 确实不需要这个头时（例如前端改用别的校时方式），用
 * {@code youyu.gateway.server-time-header-enabled=false} 整体关掉。
 */
@Component
@ConditionalOnProperty(prefix = "youyu.gateway", name = "server-time-header-enabled",
        havingValue = "true", matchIfMissing = true)
public class ServerTimeHeaderFilter implements GlobalFilter, Ordered {

    /** 响应头名：服务端当前时间（epoch 毫秒，字符串形式） */
    public static final String HEADER_SERVER_TIME = "X-Server-Time";

    @Override
    public Mono<Void> filter(final ServerWebExchange exchange, final GatewayFilterChain chain) {
        // 在 chain 之前设置：此时响应头尚未 commit，
        // 因此验签失败、限流拒绝等"短路"响应同样会带上，前端才能据此校正后重试
        exchange.getResponse().getHeaders().set(HEADER_SERVER_TIME,
                String.valueOf(System.currentTimeMillis()));
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        // 必须排在 ApiSignatureFilter / PermissionFilter 之前：
        // 它们在失败时会直接写响应并短路，晚于它们就没有机会再补头
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
