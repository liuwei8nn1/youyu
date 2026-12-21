package com.youyu.ai.domain.model;

/**
 * 文档级切块参数（落库快照：上传时解析保存，不随全局默认值变化）。
 * <p>
 * 范围与相互关系校验统一在 {@code KnowledgeChunkPolicy#isValid} 维护。
 */
public record KnowledgeChunkParams(int targetChars, int maxChars, int overlapChars, int minChars) {
}
