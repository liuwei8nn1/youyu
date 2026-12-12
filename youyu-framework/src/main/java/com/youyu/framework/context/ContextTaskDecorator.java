package com.youyu.framework.context;

import java.util.Map;

import com.youyu.common.context.UserInfo;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * 线程池上下文透传：把提交线程的用户信息、登录态商户号和 MDC（TraceId）带到执行线程，
 * 任务结束后恢复执行线程原有上下文。
 * <p>
 * 只透传登录态商户号（{@link MerchantContextHolder#getLoginMerchantId()}），
 * <b>不透传</b> {@code runWithoutTenantScope} / {@code runAsMerchant} 的显式作用域：
 * 异步任务如果需要跨商户或平台权限，应由任务自己显式声明，避免隐式越权。
 * <p>
 * 用于 {@code ThreadPoolTaskExecutor} 时直接 {@code setTaskDecorator(INSTANCE)}；
 * 自建池可继承 {@code ContextAwareThreadPoolTaskExecutor}。
 */
public final class ContextTaskDecorator implements TaskDecorator {

    public static final ContextTaskDecorator INSTANCE = new ContextTaskDecorator();

    private ContextTaskDecorator() {
    }

    @Override
    public Runnable decorate(Runnable task) {
        final UserInfo userInfo = UserContextHolder.getUserInfo();
        final Long merchantId = MerchantContextHolder.getLoginMerchantId();
        final Map<String, String> mdc = MDC.getCopyOfContextMap();

        return () -> {
            final UserInfo previousUserInfo = UserContextHolder.getUserInfo();
            final Long previousMerchantId = MerchantContextHolder.getLoginMerchantId();
            final Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            try {
                UserContextHolder.setUserInfo(userInfo);
                MerchantContextHolder.setMerchantId(merchantId);
                applyMdc(mdc);
                task.run();
            } finally {
                UserContextHolder.setUserInfo(previousUserInfo);
                MerchantContextHolder.setMerchantId(previousMerchantId);
                applyMdc(previousMdc);
            }
        };
    }

    private static void applyMdc(Map<String, String> context) {
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
