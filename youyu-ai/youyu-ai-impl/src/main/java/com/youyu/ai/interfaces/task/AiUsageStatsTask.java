package com.youyu.ai.interfaces.task;

import com.youyu.ai.application.service.AiUsageStatsApplicationService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI 用量日聚合的触发入口（触发适配器）。
 * <p>
 * 触发属于「协议」问题，放在接口层：本地 / 单机用 Spring 调度，上生产把本类换成
 * {@code @XxlJob} handler 即可，核心逻辑仍在 {@link AiUsageStatsApplicationService}，
 * 不随调度方式变化。以后要 HTTP 手工补算，也在本包加一个入口，不要去污染
 * {@code /internal} 的服务间契约。
 * <p>
 * 不吞异常：{@code fixedDelay} 下 Spring 会记录异常并继续下一轮，失败可在日志里看到。
 */
@Slf4j
@Component
public class AiUsageStatsTask {

    @Resource
    private AiUsageStatsApplicationService aiUsageStatsApplicationService;

    /**
     * 每 {@code youyu.ai.usage.rebuild-interval-ms}（默认 5 分钟）重算「今天 + 昨天」。
     */
    @Scheduled(fixedDelayString = "${youyu.ai.usage.rebuild-interval-ms:300000}",
            initialDelayString = "${youyu.ai.usage.rebuild-initial-delay-ms:60000}")
    public void rebuildRecent() {
        log.debug("AI 用量日聚合开始");
        aiUsageStatsApplicationService.rebuildRecent();
    }
}
