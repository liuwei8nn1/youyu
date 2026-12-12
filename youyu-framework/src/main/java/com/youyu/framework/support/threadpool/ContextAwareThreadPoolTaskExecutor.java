package com.youyu.framework.support.threadpool;

import com.youyu.framework.context.ContextTaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 默认带上下文透传的线程池，自建线程池时用它替代 {@code new ThreadPoolTaskExecutor()}。
 * <p>
 * 透传 {@code UserInfo}、登录态商户号和 MDC（TraceId），执行完恢复工作线程原有上下文；
 * 不透传 {@code runWithoutTenantScope} / {@code runAsMerchant} 的显式作用域。
 */
public class ContextAwareThreadPoolTaskExecutor extends ThreadPoolTaskExecutor {

    public ContextAwareThreadPoolTaskExecutor() {
        setTaskDecorator(ContextTaskDecorator.INSTANCE);
    }
}
