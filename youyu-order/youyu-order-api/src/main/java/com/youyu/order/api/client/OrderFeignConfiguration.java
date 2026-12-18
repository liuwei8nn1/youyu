package com.youyu.order.api.client;

import feign.Request;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.TimeUnit;

/**
 * 订单 Feign 客户端专属配置（通过 {@code @FeignClient(configuration = ...)} 挂载）。
 * <p>
 * 订单内部查询是轻量只读接口，调用方（商品删除前校验、AI 会话订单上下文）都不应被
 * Feign 默认的 10s 连接 / 60s 读取拖住：超时跟着客户端一起下发，快速失败后由调用方降级。
 * <p>
 * 本类在 {@code com.youyu.order.api.client} 下，不会被业务服务组件扫描到，
 * 只在 Feign 为该客户端创建的子上下文里生效，不污染全局配置。
 */
public class OrderFeignConfiguration {

    /** 连接超时（毫秒）：订单服务没起来时快速失败 */
    private static final int CONNECT_TIMEOUT_MS = 1_000;

    /** 读取超时（毫秒）：按 user_id 查最近订单是走索引的轻量查询 */
    private static final int READ_TIMEOUT_MS = 2_000;

    @Bean
    public Request.Options orderRequestOptions() {
        return new Request.Options(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS,
                READ_TIMEOUT_MS, TimeUnit.MILLISECONDS, true);
    }
}
