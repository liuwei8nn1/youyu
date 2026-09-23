package com.youyu.framework.mq.enhancer;

/**
 * 重试策略配置
 * <p>
 * 退避公式：delay = min(initialIntervalMs * multiplier^retryCount, maxIntervalMs)
 */
public record RetryPolicy(
        int maxAttempts,
        long initialIntervalMs,
        int multiplier,
        long maxIntervalMs
) {
    /** 计算第 retryCount+1 次重试的延时毫秒数 */
    public long computeDelayMs(int retryCount) {
        if (retryCount <= 0) {
            return initialIntervalMs;
        }
        long delay = initialIntervalMs;
        for (int i = 0; i < retryCount && delay < maxIntervalMs; i++) {
            delay = Math.min(delay * multiplier, maxIntervalMs);
        }
        return delay;
    }

    /** 是否可以继续重试 */
    public boolean canRetry(int currentRetryCount) {
        return currentRetryCount < maxAttempts;
    }
}
