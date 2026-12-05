package com.youyu.starter.autoconfigure.job;

import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import lombok.extern.slf4j.Slf4j;

/**
 * MQ 消息补偿 xxl-job 处理器
 * <p>
 * 调度中心配置：Handler 名称 {@code mqCompensationJob}，无任务参数。
 * <p>
 * 为什么每个服务都可以注册同名 Handler：
 * <ul>
 *   <li>各服务的执行器 AppName 取 {@code spring.application.name}，在调度中心是独立的执行器分组；</li>
 *   <li>{@link MessageCompensationService} 内部按 {@code service_name} 过滤待补偿记录，
 *       即使多个服务共用一张补偿表，也只会重发自己的记录，不会串服务。</li>
 * </ul>
 * 核心逻辑仍在 {@link MessageCompensationService}，这里只是触发入口；
 * 换 Quartz / ElasticJob 等调度框架时只需替换本处理器。
 * <p>
 * 注意：本 Handler 与 {@code MqCompensationTask}（{@code @Scheduled}）二选一即可。
 * 生产用 XXL-Job 保证单实例执行；本地 dev 由框架的 dev 专用调度兜底。
 */
@Slf4j
public class MqCompensationJobHandler {

    private final MessageCompensationService compensationService;

    public MqCompensationJobHandler(MessageCompensationService compensationService) {
        this.compensationService = compensationService;
    }

    @XxlJob("mqCompensationJob")
    public void mqCompensationJob() {
        try {
            var result = compensationService.execute();
            String summary = "扫描=%d, 成功=%d, 待重试=%d, 需人工介入=%d, 被抢占=%d"
                    .formatted(result.scanned(), result.success(), result.retryScheduled(),
                            result.abandoned(), result.skippedByLock());
            log.info("[MQ补偿任务] 完成: {}", summary);
            XxlJobHelper.log(summary);
            if (result.abandoned() > 0) {
                // 有记录达到最大重试次数，需要人工介入；调度中心标记失败以便告警
                XxlJobHelper.handleFail("存在需人工介入的记录: " + result.abandoned());
            } else {
                XxlJobHelper.handleSuccess(summary);
            }
        } catch (Exception e) {
            log.error("[MQ补偿任务] 执行异常", e);
            XxlJobHelper.handleFail("执行异常: " + e.getMessage());
        }
    }
}
