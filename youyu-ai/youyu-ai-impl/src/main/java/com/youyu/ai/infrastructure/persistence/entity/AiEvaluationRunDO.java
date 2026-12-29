package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 知识库评测运行记录持久化对象（对应 {@code yy_ai_evaluation_run}）。
 * <p>可重建、可裁剪的运行流水，继承 BaseDO 物理删除。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_evaluation_run")
public class AiEvaluationRunDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String STATUS = "status";
    public static final String PROGRESS_CURRENT = "progress_current";
    public static final String PROGRESS_TOTAL = "progress_total";
    public static final String SUMMARY_JSON = "summary_json";
    public static final String REPORT_JSON = "report_json";
    public static final String ERROR_MESSAGE = "error_message";
    public static final String STARTED_AT = "started_at";
    public static final String FINISHED_AT = "finished_at";

    private String name;
    private Long docId;
    private String docTitle;
    private String scopeType;
    private String scopeJson;
    private String suiteVersion;
    private String suiteSha256;
    private String sourceSha256;
    private String mode;
    private String suiteJson;
    private String caseIdsJson;
    private String status;
    private Integer progressCurrent;
    private Integer progressTotal;
    private String summaryJson;
    private String reportJson;
    private String errorMessage;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}