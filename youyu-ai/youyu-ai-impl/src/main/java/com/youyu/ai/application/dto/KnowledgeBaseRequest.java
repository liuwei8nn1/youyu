package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 知识库创建 / 更新请求。
 */
@Data
@CheckForm
public class KnowledgeBaseRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 更新时必填；创建时忽略 */
    private Long id;

    /** 知识库名称，必填，最长 100 字 */
    private String name;

    /** 知识库说明，可空，最长 500 字 */
    private String description;

    /** 可见性：PUBLIC 所有用户可检索（默认）；RESTRICTED 仅 owner 与授权用户可检索 */
    private String visibility;

    /** RESTRICTED 时额外可见的用户 ID 列表 */
    private List<Long> userIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(name != null && !name.isBlank(), AiI18nKey.AI_KNOWLEDGE_BASE_NAME_REQUIRED);
        AssertParam.assertTrue(name == null || name.trim().length() <= 100,
                AiI18nKey.AI_KNOWLEDGE_BASE_NAME_TOO_LONG, 100);
        AssertParam.assertTrue(description == null || description.length() <= 500,
                AiI18nKey.AI_KNOWLEDGE_BASE_DESCRIPTION_TOO_LONG, 500);
        AssertParam.assertTrue(visibility == null || visibility.isBlank()
                        || AiKnowledgeBase.VISIBILITY_PUBLIC.equals(visibility)
                        || AiKnowledgeBase.VISIBILITY_RESTRICTED.equals(visibility),
                AiI18nKey.AI_KNOWLEDGE_BASE_VISIBILITY_INVALID);
        AssertParam.assertTrue(userIds == null || userIds.stream().allMatch(id -> id != null && id > 0),
                AiI18nKey.AI_KNOWLEDGE_BASE_GRANT_INVALID);
    }
}