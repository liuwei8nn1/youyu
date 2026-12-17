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
    private static final int PROVIDER_CODE_MAX = 64;
    private static final int FALLBACK_CODE_MAX = 64;
    private static final int MODEL_OVERRIDE_MAX = 100;

    /** 主键；为空表示新建 */
    private Long id;

    /** 场景编码，新建时必填，取值见 {@link AiScene} */
    private String sceneCode;

    /** 主提供商编码，必填 */
    private String providerCode;

    /** 降级提供商编码，可空 */
    private String fallbackCode;

    /** 场景级模型覆盖，可空 */
    private String modelOverride;

    /** 场景级温度覆盖，可空，0-1 */
    private Double temperature;

    /** 场景级最大输出 token，可空，1-8192 */
    private Integer maxTokens;

    /** 场景级日额度，可空 */
    private Integer dailyQuota;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null || (sceneCode != null && AiScene.of(sceneCode) != null),
                AiI18nKey.AI_ROUTE_SCENE_INVALID);
        AssertParam.assertTrue(providerCode != null && !providerCode.isBlank(), AiI18nKey.AI_ROUTE_PROVIDER_REQUIRED);
        AssertParam.assertTrue(providerCode == null || providerCode.length() <= PROVIDER_CODE_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, PROVIDER_CODE_MAX);
        AssertParam.assertTrue(fallbackCode == null || fallbackCode.length() <= FALLBACK_CODE_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, FALLBACK_CODE_MAX);
        AssertParam.assertTrue(modelOverride == null || modelOverride.length() <= MODEL_OVERRIDE_MAX,
                AiI18nKey.AI_FIELD_TOO_LONG, MODEL_OVERRIDE_MAX);
        AssertParam.assertTrue(temperature == null || (temperature >= 0 && temperature <= 1),
                AiI18nKey.AI_ROUTE_TEMPERATURE_INVALID);
        AssertParam.assertTrue(maxTokens == null || (maxTokens >= MAX_TOKENS_MIN && maxTokens <= MAX_TOKENS_MAX),
                AiI18nKey.AI_ROUTE_MAX_TOKENS_INVALID, MAX_TOKENS_MIN, MAX_TOKENS_MAX);
        AssertParam.assertTrue(dailyQuota == null || dailyQuota >= 0, AiI18nKey.AI_ROUTE_QUOTA_INVALID);
    }
}
