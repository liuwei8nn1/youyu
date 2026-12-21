package com.youyu.ai.application.dto;

import lombok.Data;

import java.util.List;

/**
 * 知识库检索规划模型的 JSON 输出载体（仅内部反序列化使用）。
 */
@Data
public class KnowledgePlanPayload {

    /** 意图分类：POLICY / ORDER / PRODUCT / CHITCHAT / UNKNOWN */
    private String intent;

    /** 本轮是否需要检索知识库 */
    private Boolean needRetrieval;

    /** 需要检索时的改写查询 */
    private String rewrittenQuery;

    /** 需要检索时的词项检索关键词 */
    private List<String> keywords;
}
