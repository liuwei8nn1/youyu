package com.youyu.ai.domain.model;

/**
 * 知识库资料标题轻量投影（规划清单展示用）：只含所属库与资料标题，不加载正文 / 切块参数。
 */
public record KnowledgeDocTitle(Long kbId, String title) {
}
