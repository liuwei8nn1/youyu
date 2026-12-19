package com.youyu.ai.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 重新向量化请求：docIds 为空 = 全部 stale 资料。
 */
@Data
@Schema(description = "重新向量化请求")
public class KnowledgeReembedRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 目标资料 ID 列表；空表示全部 stale 资料 */
    @Schema(description = "目标资料 ID 列表；为空表示全部 stale 资料")
    private List<Long> docIds;
}