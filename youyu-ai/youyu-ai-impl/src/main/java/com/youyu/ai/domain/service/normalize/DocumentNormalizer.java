package com.youyu.ai.domain.service.normalize;

/**
 * 文档归一化扩展点（按扩展名分发）。
 * <p>
 * 新增格式（PDF / DOCX 等）= 新增一个 {@link org.springframework.stereotype.Component} 实现本接口并声明 {@link #extension()}，
 * 注入到 {@link DocumentNormalizerRegistry}；切块器、检索链路与管理端接口都不需要改。
 */
public interface DocumentNormalizer {

    /** 支持的扩展名（小写、不含点），如 txt / md */
    String extension();

    /**
     * 将原始文件字节归一化为 Markdown 文本。
     *
     * @param bytes 原始文件内容
     * @param title 资料标题（可用于无结构文档的兜底标题）
     * @throws com.youyu.ai.domain.model.KnowledgeProcessException 解析失败（PARSE_FAILED）
     */
    NormalizedDocument normalize(byte[] bytes, String title);
}