package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存 AI 场景路由请求（{@code id} 为空即新建）
 */
@Data
@CheckForm
public class AiSceneRouteSaveRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final int MAX_TOKENS_MIN = 1;
    private static final int MAX_TOKENS_MAX = 8192;

    /** 主键；为空表示新建 */
    private Long id;

    /** 场景编码，新建时必填，取值见 {@link AiScene} */
    private String sceneCode;

    /** 场景指定模型 ID，必填（必须是 CHAT 模型） */
    private Long modelId;

    /** 场景级温度覆盖，可空，0-1；为空时请求不下发 temperature（由模型自身默认决定） */
    private Double temperature;

    /** 场景级最大输出 token，可空，1-8192 */
    private Integer maxTokens;

    /** 场景级日额度，可空 */
    private Integer dailyQuota;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null || (sceneCode != null && AiScene.of(sceneCode) != null),
                AiI18nKey.AI_ROUTE_SCENE_INVALID);
        AssertParam.assertTrue(modelId != null, AiI18nKey.AI_ROUTE_MODEL_REQUIRED);
        AssertParam.assertTrue(temperature == null || (temperature >= 0 && temperature <= 1),
                AiI18nKey.AI_ROUTE_TEMPERATURE_INVALID);
        AssertParam.assertTrue(maxTokens == null || (maxTokens >= MAX_TOKENS_MIN && maxTokens <= MAX_TOKENS_MAX),
                AiI18nKey.AI_ROUTE_MAX_TOKENS_INVALID, MAX_TOKENS_MIN, MAX_TOKENS_MAX);
        AssertParam.assertTrue(dailyQuota == null || dailyQuota >= 0, AiI18nKey.AI_ROUTE_QUOTA_INVALID);
    }
}
