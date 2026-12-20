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

    private static final int SEPARATOR_MAX_CHARS = 32;
    private static final int MAX_TOKENS_MIN = 50;
    private static final int MAX_TOKENS_MAX = 2000;

    /** 资料标题（展示为来源名） */
    @Schema(description = "资料标题，必填，最长 200 字")
    private String title;

    /** 文件服务 fileId */
    @Schema(description = "文件服务 fileId（字符串形式）")
    private String fileId;

    /** 政策生效时间，可空 */
    @Schema(description = "政策生效时间，可空")
    private LocalDateTime effectiveAt;

    /** 仅 TXT 生效：自定义分隔符（按它强制切块边界），支持 \\n / \\t / \\r 转义，可空 */
    @Schema(description = "TXT 自定义分隔符，可空；按它强制切块边界，支持 \\n 转义")
    private String txtSeparator;

    /** 仅 TXT 生效：单切片最大 token（按 chars-per-token 估算换算），50~2000，可空 */
    @Schema(description = "TXT 单切片最大 token（估算，50~2000），可空")
    private Integer maxTokens;

    @Override
    public void validate() {
        AssertParam.assertTrue(title != null && !title.isBlank(), AiI18nKey.AI_KNOWLEDGE_TITLE_REQUIRED);
        AssertParam.assertTrue(title == null || title.length() <= 200, AiI18nKey.AI_KNOWLEDGE_TITLE_TOO_LONG, 200);
        AssertParam.assertTrue(fileId != null && !fileId.isBlank(), AiI18nKey.AI_KNOWLEDGE_FILE_ID_REQUIRED);
        AssertParam.assertTrue(fileId == null || fileId.length() <= 64, AiI18nKey.AI_FIELD_TOO_LONG, 64);
        AssertParam.assertTrue(txtSeparator == null || txtSeparator.length() <= SEPARATOR_MAX_CHARS,
                AiI18nKey.AI_KNOWLEDGE_SEPARATOR_TOO_LONG, SEPARATOR_MAX_CHARS);
        AssertParam.assertTrue(maxTokens == null || (maxTokens >= MAX_TOKENS_MIN && maxTokens <= MAX_TOKENS_MAX),
                AiI18nKey.AI_KNOWLEDGE_MAX_TOKENS_INVALID, MAX_TOKENS_MIN, MAX_TOKENS_MAX);
    }
}