package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 知识库视图（管理端列表 / 编辑回显）。
 */
@Data
public class KnowledgeBaseVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String name;
    private String description;
    /** PUBLIC 所有用户可检索；RESTRICTED 仅 owner 与授权用户可检索 */
    private String visibility;
    private Long ownerId;
    /** RESTRICTED 时额外可见的用户 ID 列表 */
    private List<Long> grantUserIds;
    private Long docCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}