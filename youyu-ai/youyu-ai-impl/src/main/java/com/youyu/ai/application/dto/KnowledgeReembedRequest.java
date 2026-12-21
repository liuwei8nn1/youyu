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

    /** 目标资料 ID 列表；空表示全部 stale 资料 */
    private List<Long> docIds;
}