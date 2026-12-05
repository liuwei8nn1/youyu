package com.youyu.framework.mq.enhancer.dlq;

/**
 * 死信表状态统计（运维观测用）
 *
 * @param pending       待处理（status=0）
 * @param replayed      重放成功（status=1）
 * @param replayFailed  重放失败（status=2，可再次重放）
 * @param ignored       已忽略（status=3）
 */
public record DeadLetterStats(long pending, long replayed, long replayFailed, long ignored) {

    public boolean hasPending() {
        return pending > 0;
    }
}
