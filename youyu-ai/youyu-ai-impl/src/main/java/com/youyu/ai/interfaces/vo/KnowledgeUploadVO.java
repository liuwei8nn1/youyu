package com.youyu.ai.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识库资料登记结果。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeUploadVO {

    private Long docId;
    private String status;
}