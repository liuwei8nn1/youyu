package com.youyu.framework.idempotent;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 幂等组件配置属性
 * <p>
 * 配置示例（application.yml）：
 * <pre>{@code
 * youyu:
 *   idempotent:
 *     enabled: true       # 总开关，默认开启
 *     token-ttl: 600      # 一次性 token 有效期（秒），默认 10 分钟
 * }</pre>
 * <p>
 * TTL 说明：token 是「先取后用」，中间隔着用户填表/确认的操作间隔，
 * 因此有效期需覆盖「领取 → 真正提交」的完整时长。10 分钟对下单/支付等场景足够；
 * 过短会导致用户操作稍久 token 就失效，过长则会让失效 token 长时间占用 Redis 内存。
 * <p>
 * 注：最小消费间隔（防脚本秒提交）不是全局配置，而是 {@code @Idempotent} 注解的
 * {@code minInterval} 属性——它是场景级参数，不同场景合理间隔不同，由业务按场景填写。
 */
@Data
@ConfigurationProperties(prefix = "youyu.idempotent")
public class IdempotentProperties {

	/** 是否启用幂等组件（默认开启） */
	private boolean enabled = true;

	/** 一次性 token 有效期（秒），默认 600 秒（10 分钟） */
	private long tokenTtl = 600L;
}
