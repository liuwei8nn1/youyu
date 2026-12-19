package com.youyu.ai.application.config;

import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 知识库配置（{@code youyu.ai.knowledge.*}）。
 * <p>
 * 字段默认值与《RAG 与知识库设计》第十二章一致，Nacos / application.yml 可覆盖。
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.ai.knowledge")
public class KnowledgeProperties {

    /** 单个文件大小上限（字节） */
    private long maxFileSize = 10_485_760L;

    /** 允许的扩展名（小写，无点） */
    private List<String> allowedExtensions = List.of("txt", "md");

    /** 单个文档归一化后的最大字符数（去空白），超过置 TOO_LONG */
    private int maxDocChars = 200_000;

    /** PENDING 轮询间隔（毫秒） */
    private long processPollIntervalMs = 5_000L;

    /** 并发工作槽位数（认领数量 = 空闲槽位数） */
    private int processConcurrency = 2;

    /** PROCESSING 超时收尾（分钟） */
    private int processTimeoutMinutes = 15;

    /** embedding 单批切片数 */
    private int embeddingBatchSize = 16;

    /** embedding 调用最大重试次数（不含首次） */
    private int embeddingMaxRetries = 2;

    /** 检索时 query embedding 超时（毫秒），超时降级仅词项通道 */
    private long queryEmbedTimeoutMs = 5_000L;

    private Chunk chunk = new Chunk();
    private Retrieve retrieve = new Retrieve();
    private Debug debug = new Debug();

    /**
     * 切块参数指纹：归一化器 / 切块器版本 + 目标长度 / 上限 / 重叠 / 最小长度。
     * 指纹变化时 reprocess 会按 raw_text 重新切块，不变化时只重算向量。
     */
    public String chunkConfigHash() {
        String raw = "v" + chunk.getVersion()
                + "|target=" + chunk.getTargetChars()
                + "|max=" + chunk.getMaxChars()
                + "|overlap=" + chunk.getOverlapChars()
                + "|min=" + chunk.getMinChars();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    @Data
    public static class Chunk {
        private int version = 1;
        private int targetChars = 400;
        private int maxChars = 500;
        private int overlapChars = 60;
        private int minChars = 50;
    }

    @Data
    public static class Retrieve {
        /** 生产词项通道策略：BM25（ParadeDB pg_search）/ TS_RANK（PG ts_rank_cd），两者都用 pdb.jieba 分词 */
        private KnowledgeLexicalStrategy lexicalStrategy = KnowledgeLexicalStrategy.BM25;
        private int vectorTopK = 20;
        private int lexicalTopK = 20;
        private int fusionTopK = 8;
        private int rrfK = 60;
        private double vectorMaxDistance = 0.35;
        private int maxPerDoc = 3;
        private int maxContextChars = 3000;
        private boolean includePreviousQuestion = true;
    }

    @Data
    public static class Debug {
        private int maxTopK = 50;
    }
}