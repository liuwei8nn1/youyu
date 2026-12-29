package com.youyu.ai.application.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 重新向量化请求：docIds 为空 = 全部 stale 资料。
 */
@Data
public class KnowledgeReembedRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 目标资料 ID 列表；空表示按 kbId（空则全部）筛选 stale 资料 */
    private List<Long> docIds;

    /** 目标知识库 ID；可空，传了只重新向量化该知识库下的 stale 资料 */
    private Long kbId;
}