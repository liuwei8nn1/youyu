package com.youyu.framework.idempotent.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口幂等注解（基于一次性 token）
 * <p>
 * 语义：被标注的方法要求调用方先通过 {@code GET /idempotent/token} 获取一个一次性 token，
 * 并在请求参数中携带；服务端校验 token 存在且归属当前用户后，原子消费（删除），再执行方法。
 * 同一个 token 第二次提交时校验失败、拦截拒绝，从而保证「同一用户同一场景」不会重复执行。
 * <p>
 * <b>与 {@code @AntiShake} 的区别</b>：AntiShake 是「时间窗去重」，窗口过期后同参数请求会再次放行；
 * 幂等是「一次性消费」，token 一旦用掉就永久失效，适合下单、支付、扣款等不允许重复执行的写操作。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @Idempotent(scene = "order:create", minInterval = 2)
 * @PostMapping("/create")            // 方法级映射只允许单段，见 docs/规范/开发规范.md
 * public Result<Long> createOrder(@RequestBody CreateOrderRequest request) {
 *     // request.idempotentToken 为前端先通过 GET /idempotent/token?scene=order:create 获取的 token
 * }
 * }</pre>
 *
 * @see com.youyu.framework.idempotent.IdempotentService token 发放与消费
 * @see com.youyu.framework.idempotent.aspect.IdempotentAspect 切面
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Idempotent {

	/**
	 * 幂等场景标识（如 {@code order:create}、{@code pay:submit}）。
	 * <p>
	 * 同一用户在同一场景下领取的 token 才可互认；不同场景的 token 相互隔离。
	 * 用于拼接 Redis key，建议用「服务:动作」命名，避免跨服务冲突。
	 */
	String scene();

	/**
	 * 从方法参数中提取幂等 token 的 SpEL 表达式。
	 * <p>
	 * 默认取 {@code #request.idempotentToken}，即请求 DTO 里的 {@code idempotentToken} 字段；
	 * 若 token 放在单独参数或不同字段，可显式指定，如 {@code #token} 或 {@code #req.token}。
	 */
	String tokenExpression() default "#request.idempotentToken";

	/**
	 * 最小消费间隔（秒），默认 0 表示不启用。
	 * <p>
	 * 大于 0 时：token 从「签发」到「被消费」的时间间隔小于该值，判定为脚本秒提交
	 * （正常人工「领 token → 填表 → 提交」不可能这么快），直接拒绝。
	 * <p>
	 * 这是「场景级」参数，不同场景的合理间隔不同：秒杀类接口可设 1~2 秒，
	 * 需要人工确认的复杂表单可设更大；因此放在注解上按场景填，而非全局配置。
	 */
	long minInterval() default 0L;
}
