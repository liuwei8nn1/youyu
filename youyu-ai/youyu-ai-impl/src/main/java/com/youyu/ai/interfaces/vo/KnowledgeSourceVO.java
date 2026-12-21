package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 回答引用来源（SSE {@code sources} 事件与消息表 {@code sources} 列共用同一份结构）。
 * <p>
 * 编号仅在本轮有效：下一轮重新检索重新编号，前端按每条消息自己的来源渲染引用。
 */
@Data
public class KnowledgeSourceVO {

    /** 本轮编号（1 起），与系统提示里的 {@code [1]} 一致 */
    private Integer index;
    /** 来源资料 ID */
    private Long docId;
    /** 来源切片 ID */
    private Long chunkId;
    /** 资料标题 */
    private String title;
    /** 章节路径（资料内层级，可空） */
    private String sectionPath;
    /** 切片正文前 80 字，供引用卡片展示 */
    private String snippet;
    /** 资料生效时间；资料未设置时为空 */
    private LocalDateTime effectiveAt;
}
