package com.youyu.ai.application.config;

import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.service.knowledge.MarkdownChunker;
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
     * 切块参数指纹：归一化器 / 切块器版本 + 目标长度 / 上限 / 重叠 / 最小长度
     * + 文档级 TXT 选项（自定义分隔符 / 最大 token）。
     * 指纹变化时 reprocess 会按 raw_text 重新切块，不变化时只重算向量。
     */
    public String chunkConfigHash(String txtSeparator, Integer maxTokens) {
        String raw = "v" + chunk.getVersion()
                + "|target=" + chunk.getTargetChars()
                + "|max=" + chunk.getMaxChars()
                + "|overlap=" + chunk.getOverlapChars()
                + "|min=" + chunk.getMinChars()
                + "|charsPerToken=" + chunk.getCharsPerToken()
                + "|separator=" + (txtSeparator == null ? "" : txtSeparator)
                + "|maxTokens=" + (maxTokens == null ? "" : maxTokens);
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
        /** token 估算换算：1 token ≈ charsPerToken 个字符（中文/英文混合的经验值，与模型摘要估算口径一致） */
        private int charsPerToken = 2;

        /**
         * 计算文档生效的切块配置：TXT 文档级 maxTokens 按 charsPerToken 换算成字符上限，
         * 目标长度按原 target/max 比例同步缩放；未设置 maxTokens 时使用全局默认值。
         */
        public MarkdownChunker.ChunkConfig toChunkConfig(Integer maxTokens) {
            int effectiveMax = maxChars;
            int effectiveTarget = targetChars;
            if (maxTokens != null) {
                effectiveMax = Math.max(50, (int) Math.round(maxTokens * (double) charsPerToken));
                double ratio = maxChars <= 0 ? 0.8 : (double) targetChars / maxChars;
                effectiveTarget = Math.max(30, (int) Math.round(effectiveMax * ratio));
            }
            return new MarkdownChunker.ChunkConfig(effectiveTarget, effectiveMax, overlapChars, minChars);
        }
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
        /** 词项查询停用词（忽略大小写）：只过滤虚词 / 疑问词，有意义单字（如「退」）保留 */
        private List<String> stopwords = new java.util.ArrayList<>(List.of(
                "的", "了", "吗", "呢", "吧", "啊", "呀", "哦", "嗯", "和", "与", "及", "或",
                "在", "是", "就", "都", "也", "还", "被", "把", "对", "于", "为", "以", "而", "其",
                "这", "那", "个", "们", "我", "你", "他", "她", "它", "我们", "你们", "他们",
                "怎么", "如何", "什么", "哪些", "哪里", "是否", "能否", "请问", "一下", "这个", "那个"));
    }

    @Data
    public static class Debug {
        private int maxTopK = 50;
    }
}