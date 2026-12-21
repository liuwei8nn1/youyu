package com.youyu.ai.domain.service.knowledge;

import com.youyu.ai.domain.model.KnowledgeChunkParams;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 文档级切块参数策略（纯函数）：全局默认值 + TXT maxTokens 换算 + 有效参数校验 + 文档级指纹。
 * <p>
 * 切块参数按资料保存，不随全局默认值或配置变化漂移；指纹只由算法版本 + 本篇有效参数 + TXT 分隔符决定。
 * 调整默认值 / 算法 / {@code CHARS_PER_TOKEN} 时同步 {@link #VERSION}，并按文档重新切块。
 */
public final class KnowledgeChunkPolicy {

    /** 归一化器 / 切块器版本，参与文档级切块指纹 */
    public static final int VERSION = 1;

    public static final int DEFAULT_TARGET_CHARS = 400;
    public static final int DEFAULT_MAX_CHARS = 500;
    public static final int DEFAULT_OVERLAP_CHARS = 60;
    public static final int DEFAULT_MIN_CHARS = 50;

    public static final int MIN_TARGET_CHARS = 50;
    public static final int MAX_TARGET_CHARS = 2000;
    public static final int MIN_MAX_CHARS = 100;
    public static final int MAX_MAX_CHARS = 4000;
    public static final int MIN_OVERLAP_CHARS = 0;
    public static final int MAX_OVERLAP_CHARS = 500;
    public static final int MIN_MIN_CHARS = 0;
    public static final int MAX_MIN_CHARS = 500;

    /** TXT maxTokens 估算换算：1 token ≈ N 字符（中文/英文混合经验值，与模型摘要估算口径一致） */
    public static final int CHARS_PER_TOKEN = 2;

    /** 未显式指定目标长度时，按上限的 80% 推导（与默认 400 / 500 一致） */
    private static final double DEFAULT_TARGET_RATIO = 0.8;

    private KnowledgeChunkPolicy() {
    }

    /**
     * 解析上传时的有效切块参数：空字段用默认值；给了 TXT maxTokens 时按 charsPerToken 换算字符上限并等比缩放目标长度。
     * <p>
     * {@code maxTokens} 与显式 {@code targetChars / maxChars} 互斥，由请求校验拦截，这里按 maxTokens 优先换算。
     */
    public static KnowledgeChunkParams resolve(Integer targetChars, Integer maxChars, Integer overlapChars, Integer minChars,
                                 Integer maxTokens) {
        int resolvedMax;
        int resolvedTarget;
        if (maxTokens != null) {
            resolvedMax = Math.max(MIN_MAX_CHARS, (int) Math.round(maxTokens * (double) CHARS_PER_TOKEN));
            resolvedTarget = defaultTargetForMax(resolvedMax);
        } else {
            resolvedMax = maxChars != null ? maxChars : DEFAULT_MAX_CHARS;
            if (targetChars != null) {
                resolvedTarget = targetChars;
            } else if (maxChars != null) {
                resolvedTarget = defaultTargetForMax(resolvedMax);
            } else {
                resolvedTarget = DEFAULT_TARGET_CHARS;
            }
        }
        // 未显式指定的重叠 / 最小长度按目标长度收敛，避免自定义小目标长度时被默认值反向卡成非法组合
        int resolvedOverlap = overlapChars != null ? overlapChars
                : Math.min(DEFAULT_OVERLAP_CHARS, Math.max(0, resolvedTarget - 1));
        int resolvedMin = minChars != null ? minChars : Math.min(DEFAULT_MIN_CHARS, resolvedTarget);
        return new KnowledgeChunkParams(resolvedTarget, resolvedMax, resolvedOverlap, resolvedMin);
    }

    private static int defaultTargetForMax(int maxChars) {
        int derived = (int) Math.round(maxChars * DEFAULT_TARGET_RATIO);
        return Math.min(MAX_TARGET_CHARS, Math.max(MIN_TARGET_CHARS, derived));
    }

    /**
     * 校验参数范围与相互关系：目标 / 上限 / 重叠 / 最小长度均在各自范围内，且 target ≤ max、overlap < target、min ≤ target。
     */
    public static boolean isValid(KnowledgeChunkParams params) {
        if (params == null) {
            return false;
        }
        int target = params.targetChars();
        int max = params.maxChars();
        int overlap = params.overlapChars();
        int min = params.minChars();
        if (target < MIN_TARGET_CHARS || target > MAX_TARGET_CHARS
                || max < MIN_MAX_CHARS || max > MAX_MAX_CHARS
                || overlap < MIN_OVERLAP_CHARS || overlap > MAX_OVERLAP_CHARS
                || min < MIN_MIN_CHARS || min > MAX_MIN_CHARS) {
            return false;
        }
        return target <= max && overlap < target && min <= target;
    }

    public static MarkdownChunker.ChunkConfig toChunkConfig(KnowledgeChunkParams params) {
        return new MarkdownChunker.ChunkConfig(params.targetChars(), params.maxChars(),
                params.overlapChars(), params.minChars());
    }

    /**
     * 文档级切块指纹：算法版本 + 本篇有效参数 + TXT 分隔符（不复用全局默认值，不受以后改配置影响）。
     */
    public static String fingerprint(KnowledgeChunkParams params, String txtSeparator) {
        String raw = "v" + VERSION
                + "|target=" + params.targetChars()
                + "|max=" + params.maxChars()
                + "|overlap=" + params.overlapChars()
                + "|min=" + params.minChars()
                + "|separator=" + (txtSeparator == null ? "" : txtSeparator);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
