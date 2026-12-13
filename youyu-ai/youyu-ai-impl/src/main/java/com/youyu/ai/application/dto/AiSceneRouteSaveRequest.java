package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 保存 AI 场景路由请求（{@code id} 为空即新建）
 */
@Data
@CheckForm(label = "保存 AI 场景路由")
public class AiSceneRouteSaveRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final int MAX_TOKENS_MIN = 1;
    private static final int MAX_TOKENS_MAX = 8192;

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
        if (id == null && (sceneCode == null || AiScene.of(sceneCode) == null)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ROUTE_SCENE_INVALID));
        }
        if (providerCode == null || providerCode.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ROUTE_PROVIDER_REQUIRED));
        }
        if (temperature != null && (temperature < 0 || temperature > 1)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ROUTE_TEMPERATURE_INVALID));
        }
        if (maxTokens != null && (maxTokens < MAX_TOKENS_MIN || maxTokens > MAX_TOKENS_MAX)) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ROUTE_MAX_TOKENS_INVALID,
                    new Object[] { String.valueOf(MAX_TOKENS_MIN), String.valueOf(MAX_TOKENS_MAX) }));
        }
        if (dailyQuota != null && dailyQuota < 0) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_ROUTE_QUOTA_INVALID));
        }
    }
}
