package com.youyu.ai.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识库资料登记结果。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "知识库资料登记结果")
public class KnowledgeUploadVO {

    private Long docId;
    private String status;
}