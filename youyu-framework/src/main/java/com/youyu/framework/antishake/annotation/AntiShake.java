package com.youyu.framework.antishake.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 参数级短窗口去重注解
 * <p>
 * 语义：同一身份 + 同一组参数，在 {@link #intervalMs()} 窗口内只放行一次。
 * <b>它不是幂等</b>：窗口过期后同样参数的请求会再次执行；它也不替代唯一索引或状态机。
 * <p>
 * Key = {@code yy:antishake:{应用名}:{keyPrefix}:{身份}:{参数后缀}}，身份默认取当前登录用户，
 * 避免不同用户的相同参数互相顶掉。
 * <p>
 * 使用示例：
 * <pre>{@code
 * // 方式1：使用 SpEL 表达式（推荐）
 * @AntiShake(
 *     intervalMs = 3000,
 *     keyPrefix = "order:create",
 *     keyExpression = "#request.productId + ':' + #request.quantity"
 * )
 *
 * // 方式2：自动生成 key（基于方法签名 + 参数 hash）
 * @AntiShake(
 *     intervalMs = 3000,
 *     keyPrefix = "order:create",
 *     useAutoKey = true
 * )
 *
 * // 方式3：指定缓存类型
 * @AntiShake(
 *     intervalMs = 3000,
 *     keyPrefix = "order:create",
 *     keyExpression = "#request.productId",
 *     cacheType = CacheType.REDIS
 * )
 * }</pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AntiShake {
    
    /**
     * 去重窗口（毫秒）
     * <p>
     * 默认 1000ms。建议按客户端重试策略设置：SDK 重试间隔 2 秒、最多 3 次时，
     * 窗口至少 5~8 秒，否则挡不住真正的重试流量。
     */
    long intervalMs() default 1000;
    
    /**
     * Key 的前缀
     * 例如："order:create"、"user:login"
     */
    String keyPrefix();
    
    /**
     * SpEL 表达式，用于从方法参数中提取 key
     * <p>
     * 示例：
     * - "#request.userId" ：提取 request 对象的 userId 字段
     * - "#userId + ':' + #productId" ：组合多个参数
     * - "#request.userId + ':' + #request.productId + ':' + #request.quantity"
     * <p>
     * 如果为空且 useAutoKey=false，则会抛出异常。
     * <p>
     * 注意：参数名依赖编译参数 {@code -parameters}，Spring Boot 父 POM 默认已开启。
     */
    String keyExpression() default "";
    
    /**
     * 是否使用方法签名 + 参数 hash 自动生成 key
     * <p>
     * 当 keyExpression 为空时，如果此值为 true，则自动基于方法全限定名和参数生成 key。
     * 优点：无需手动写表达式
     * 缺点：key 不可读，调试困难；参数里包含 MultipartFile、HttpServletRequest 等对象时不可用
     */
    boolean useAutoKey() default false;
    
    /**
     * 缓存类型
     * <ul>
     *   <li>DEFAULT：使用全局配置的缓存类型（默认）</li>
     *   <li>LOCAL：仅使用本地缓存（Caffeine），要求单实例或按用户粘性路由</li>
     *   <li>REDIS：仅使用分布式缓存（Redis），集群场景必须用这个</li>
     * </ul>
     */
    CacheType cacheType() default CacheType.DEFAULT;

    /**
     * 是否把当前身份（userId / merchantId）拼进 key
     * <p>
     * 默认 true。关闭后 key 只由参数决定，不同用户提交相同参数会互相顶掉，
     * 只有在明确需要"全局同参数只放行一次"时才关闭。
     */
    boolean includeIdentity() default true;
}
