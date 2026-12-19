package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识库资料上传登记请求。
 * <p>
 * 文件先经现有三段式上传拿到 {@code fileId}（businessType=ai-policy），再调登记接口。
 */
@Data
@CheckForm
@Schema(description = "知识库资料上传登记请求")
public class KnowledgeUploadRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 资料标题（展示为来源名） */
    @Schema(description = "资料标题，必填，最长 200 字")
    private String title;

    /** 文件服务 fileId */
    @Schema(description = "文件服务 fileId（字符串形式）")
    private String fileId;

    /** 政策生效时间，可空 */
    @Schema(description = "政策生效时间，可空")
    private LocalDateTime effectiveAt;

    @Override
    public void validate() {
        AssertParam.assertTrue(title != null && !title.isBlank(), AiI18nKey.AI_KNOWLEDGE_TITLE_REQUIRED);
        AssertParam.assertTrue(title == null || title.length() <= 200, AiI18nKey.AI_KNOWLEDGE_TITLE_TOO_LONG, 200);
        AssertParam.assertTrue(fileId != null && !fileId.isBlank(), AiI18nKey.AI_KNOWLEDGE_FILE_ID_REQUIRED);
        AssertParam.assertTrue(fileId == null || fileId.length() <= 64, AiI18nKey.AI_FIELD_TOO_LONG, 64);
    }
}