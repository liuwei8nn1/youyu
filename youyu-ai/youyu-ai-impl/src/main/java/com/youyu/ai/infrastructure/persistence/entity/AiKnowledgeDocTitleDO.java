package com.youyu.ai.infrastructure.persistence.entity;

import lombok.Data;

/**
 * 知识库资料标题投影结果：只承载规划清单展示需要的 kbId + title，
 * 不复用完整 {@code AiKnowledgeDocDO}（避免转换完整领域对象时读取未查询的切块参数等列）。
 */
@Data
public class AiKnowledgeDocTitleDO {

    private Long kbId;

    private String title;
}
