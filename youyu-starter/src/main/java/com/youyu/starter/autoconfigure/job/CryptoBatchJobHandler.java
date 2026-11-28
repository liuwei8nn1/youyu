package com.youyu.starter.autoconfigure.job;

import com.alibaba.fastjson2.JSON;
import com.youyu.framework.security.encrypt.field.batch.CryptoBatchResult;
import com.youyu.framework.security.encrypt.field.batch.CryptoBatchService;
import com.youyu.framework.security.encrypt.field.batch.CryptoBatchTask;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.extern.slf4j.Slf4j;

/**
 * 字段加密跑批 xxl-job 处理器
 * <p>
 * 在 xxl-job 调度中心配置任务：Handler 名称 {@code cryptoBatchJob}，
 * 任务参数为 {@link CryptoBatchTask} 的 JSON，例如：
 * <pre>{@code
 * {"mode":"SCAN","table":"yy_user_profile","column":"phone","idColumn":"id",
 *  "context":"user.profile.phone","deterministic":true,"batchSize":500,"dryRun":true}
 * }</pre>
 * 核心逻辑在 {@link CryptoBatchService}，此处只是触发入口——将来换 Quartz / ElasticJob 等调度框架，
 * 只需替换本处理器，跑批核心无需改动。
 */
@Slf4j
public class CryptoBatchJobHandler {

    private final CryptoBatchService cryptoBatchService;

    public CryptoBatchJobHandler(CryptoBatchService cryptoBatchService) {
        this.cryptoBatchService = cryptoBatchService;
    }

    @XxlJob("cryptoBatchJob")
    public void cryptoBatchJob() {
        String param = XxlJobHelper.getJobParam();
        if (param == null || param.isBlank()) {
            log.warn("[字段加密跑批] 任务参数为空，跳过");
            XxlJobHelper.handleFail("任务参数为空");
            return;
        }
        CryptoBatchTask task = JSON.parseObject(param, CryptoBatchTask.class);
        log.info("[字段加密跑批] 开始: mode={}, table={}, column={}, dryRun={}",
                task.getMode(), task.getTable(), task.getColumn(), task.isDryRun());
        CryptoBatchResult result = cryptoBatchService.run(task);
        log.info("[字段加密跑批] 完成: total={}, processed={}, skipped={}, failed={}",
                result.getTotal(), result.getProcessed(), result.getSkipped(), result.getFailed());
        result.getSamples().forEach(sample -> log.info("[字段加密跑批] sample: {}", sample));
        result.getErrors().forEach(error -> log.warn("[字段加密跑批] error: {}", error));
        if (task.isDryRun()) {
            log.warn("[字段加密跑批] dryRun=true，仅试算未落库");
        }
        if (result.getFailed() > 0) {
            XxlJobHelper.handleFail("存在失败行: " + result.getFailed());
        } else {
            XxlJobHelper.handleSuccess();
        }
    }
}
