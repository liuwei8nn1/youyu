package com.youyu.ai.interfaces.vo;

/**
 * 内置评测用例集描述（列表页选择用）。
 */
public record KnowledgeEvaluationSuiteVO(String version, String source, String sourceSha256, int caseCount) {
}