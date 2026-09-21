package com.youyu.framework.mq.compensation.domain.model;

/**
 * 补偿表状态统计（运维观测用）
 *
 * @param pending    待处理（status=0，含等待退避时间的记录）
 * @param processing 处理中（status=1，进程崩溃会卡在此状态，由超时回收兜底）
 * @param success    已成功重发（status=2）
 * @param failed     已达最大重试次数、需人工介入（status=3）
 */
public record CompensationStats(long pending, long processing, long success, long failed) {

    /** 需要人工介入的记录是否为空，用于告警判断 */
    public boolean hasManualInterventionNeeded() {
        return failed > 0;
    }

    @Override
    public String toString() {
        return "待处理=%d, 处理中=%d, 成功=%d, 需人工介入=%d"
            .formatted(pending, processing, success, failed);
    }
}
