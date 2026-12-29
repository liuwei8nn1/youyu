package com.youyu.ai.application.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 知识库评测运行参数（{@code youyu.ai.evaluation.*}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.ai.evaluation")
public class EvaluationProperties {

    /** 评测专用内部身份：会话/账本归属，不复用真实用户，也不污染其会话列表 */
    private long userId = 9_000_000_000_000_013L;

    /** PENDING 评测任务轮询间隔（毫秒） */
    private long pollIntervalMs = 3_000L;

    /** 评测并发槽位：默认 1，避免同时跑多组评测放大 token 消耗与资源竞争 */
    private int concurrency = 1;

    /** 运行列表返回上限 */
    private int listLimit = 50;
}