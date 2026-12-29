package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 评测运行摘要（列表用，不含逐题报告大 JSON）。
 */
@Data
public class KnowledgeEvaluationRunVO {

    private Long id;
    private String name;
    private Long docId;
    private String docTitle;
    /** 评测范围：DOC / KB / ALL */
    private String scopeType;
    /** KB 范围时为 kbIds 的 JSON 数组 */
    private String scopeJson;
    private String suiteVersion;
    private String suiteSha256;
    private String sourceSha256;
    private String mode;
    private String status;
    private Integer progressCurrent;
    private Integer progressTotal;
    private String errorMessage;
    private Map<String, Object> summary;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createTime;
}