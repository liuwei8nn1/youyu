package com.youyu.ai.domain.service.normalize;

/**
 * 归一化结果：统一转成 Markdown 文本 + 有效字符数（去空白）。
 */
public record NormalizedDocument(String markdown, int charCount) {
}