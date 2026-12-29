package com.youyu.ai.interfaces.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Map;

/**
 * 评测运行详情：摘要 + 完整报告（manifest / smoke / cases / results / summary）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class KnowledgeEvaluationDetailVO extends KnowledgeEvaluationRunVO {

    private Map<String, Object> report;
}