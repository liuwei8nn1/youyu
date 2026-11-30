package com.youyu.basics.api.operlog;

import feign.Request;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.TimeUnit;

/**
 * 操作日志 Feign 客户端的专属配置（通过 {@code @FeignClient(configuration = ...)} 挂载）。
 * <p>
 * <b>为什么放这里</b>：审计写入是在业务事务 {@code afterCommit} 里同步执行的，
 * 用 Feign 默认的 10s 连接 / 60s 读取，basics 抖动时会把业务线程挂住近一分钟。
 * 把超时跟着客户端一起下发，引用方不用为「写审计」再抄一遍 yml。
 * <p>
 * 本类不会被组件扫描到（在 {@code com.youyu.basics.api} 下，业务服务扫的是自己的包），
 * 只在 Feign 为这个客户端创建子上下文时生效，不会污染全局 Feign 配置。
 */
public class OperLogFeignConfiguration {

    /** 连接超时（毫秒）：basics 没起来时快速失败，别等 */
    private static final int CONNECT_TIMEOUT_MS = 1_000;

    /** 读取超时（毫秒）：写一条日志的正常耗时远小于此 */
    private static final int READ_TIMEOUT_MS = 3_000;

    /**
     * 覆写 Feign 客户端的超时设置。
     * <p>
     * 需要调整时，仍可用 yml 覆盖（标准 Feign 配置优先于这里的 Bean）：
     * <pre>
     * spring:
     *   cloud:
     *     openfeign:
     *       client:
     *         config:
     *           operLogFeignClient:
     *             connect-timeout: 500
     *             read-timeout: 1500
     * </pre>
     */
    @Bean
    public Request.Options operLogRequestOptions() {
        return new Request.Options(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS,
                READ_TIMEOUT_MS, TimeUnit.MILLISECONDS, true);
    }
}
