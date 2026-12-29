package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.service.KnowledgeEvaluationRunService;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 管理端发起知识库评测请求：指定单篇 READY 资料与用例集，后台异步执行。
 */
@Data
@CheckForm
public class KnowledgeEvaluationStartRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 可选：单篇资料 ID；与 kbIds 互斥，都不传表示全部知识库 */
    private Long docId;

    /** 可选：一个或多个知识库 ID；不传且 docId 为空表示全部知识库 */
    private List<Long> kbIds;

    /** 评测模式：all（检索+规划+问答，默认）/ retrieval / planned / chat */
    private String mode;

    /** 内置用例版本，如 policy-v1；与 suiteJson 二选一 */
    private String suiteVersion;

    /** 自定义用例 JSON；与 suiteVersion 二选一 */
    private String suiteJson;

    /** 可选：只跑指定用例 ID */
    private List<String> caseIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(docId == null || docId > 0, AiI18nKey.AI_EVALUATION_SCOPE_INVALID);
        AssertParam.assertTrue(docId == null || kbIds == null || kbIds.isEmpty(),
                AiI18nKey.AI_EVALUATION_SCOPE_INVALID);
        AssertParam.assertTrue(kbIds == null || !kbIds.isEmpty(), AiI18nKey.AI_EVALUATION_SCOPE_INVALID);
        AssertParam.assertTrue(kbIds == null || kbIds.stream().allMatch(id -> id != null && id > 0),
                AiI18nKey.AI_EVALUATION_SCOPE_INVALID);
        AssertParam.assertTrue(mode == null || mode.isBlank()
                || KnowledgeEvaluationRunService.SUPPORTED_MODES.contains(mode), AiI18nKey.AI_EVALUATION_MODE_INVALID);
        boolean hasBuiltin = suiteVersion != null && !suiteVersion.isBlank();
        boolean hasCustom = suiteJson != null && !suiteJson.isBlank();
        AssertParam.assertTrue(hasBuiltin || hasCustom, AiI18nKey.AI_EVALUATION_SUITE_REQUIRED);
    }
}