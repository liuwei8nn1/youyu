package com.youyu.ai.application.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 知识库部署 / 运行参数（{@code youyu.ai.knowledge.*}）。
 * <p>
 * 只保留随环境 / 部署量调整的运行参数；业务默认值全部在代码里：
 * 文档级切块参数见 {@code KnowledgeChunkPolicy}（上传时按资料解析并落库），
 * 检索调优见 {@code yy_meta} 的平台默认配置（{@code MetaType.AI_KNOWLEDGE_RETRIEVE}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.ai.knowledge")
public class KnowledgeProperties {

    /** PENDING 轮询间隔（毫秒） */
    private long processPollIntervalMs = 5_000L;

    /** 并发工作槽位数（认领数量 = 空闲槽位数） */
    private int processConcurrency = 2;

    /** 检索时 query embedding 超时（毫秒），超时降级仅词项通道 */
    private long queryEmbedTimeoutMs = 5_000L;
}
