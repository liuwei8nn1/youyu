package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.service.knowledge.KnowledgeChunkPolicy;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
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
public class KnowledgeUploadRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final int SEPARATOR_MAX_CHARS = 32;
    private static final int MAX_TOKENS_MIN = 50;
    private static final int MAX_TOKENS_MAX = 2000;

    /** 所属知识库 ID，必填 */
    private Long kbId;

    /** 资料标题（展示为来源名），必填，最长 200 字 */
    private String title;

    /** 文件服务 fileId（字符串形式），必填 */
    private String fileId;

    /** 政策生效时间，可空 */
    private LocalDateTime effectiveAt;

    /** 仅 TXT 生效：自定义分隔符（按它强制切块边界），支持 \n / \t / \r 转义，可空，最长 32 字 */
    private String txtSeparator;

    /** 仅 TXT 生效：单切片最大 token（按 chars-per-token 估算换算），50~2000，可空；与 targetChars / maxChars 互斥 */
    private Integer maxTokens;

    /** 单切片目标长度（字），可空；空则用默认值 / 按 maxChars 等比推导 */
    private Integer targetChars;

    /** 单切片最大长度（字），可空 */
    private Integer maxChars;

    /** 相邻切片重叠长度（字），可空；范围 0~500，且小于 targetChars */
    private Integer overlapChars;

    /** 末片合并最小长度（字），可空；范围 0~500，且不大于 targetChars */
    private Integer minChars;

    @Override
    public void validate() {
        AssertParam.assertTrue(kbId != null && kbId > 0, AiI18nKey.AI_KNOWLEDGE_BASE_ID_REQUIRED);
        AssertParam.assertTrue(title != null && !title.isBlank(), AiI18nKey.AI_KNOWLEDGE_TITLE_REQUIRED);
        AssertParam.assertTrue(title == null || title.length() <= 200, AiI18nKey.AI_KNOWLEDGE_TITLE_TOO_LONG, 200);
        AssertParam.assertTrue(fileId != null && !fileId.isBlank(), AiI18nKey.AI_KNOWLEDGE_FILE_ID_REQUIRED);
        AssertParam.assertTrue(fileId == null || fileId.length() <= 64, AiI18nKey.AI_FIELD_TOO_LONG, 64);
        AssertParam.assertTrue(txtSeparator == null || txtSeparator.length() <= SEPARATOR_MAX_CHARS,
                AiI18nKey.AI_KNOWLEDGE_SEPARATOR_TOO_LONG, SEPARATOR_MAX_CHARS);
        AssertParam.assertTrue(maxTokens == null || (maxTokens >= MAX_TOKENS_MIN && maxTokens <= MAX_TOKENS_MAX),
                AiI18nKey.AI_KNOWLEDGE_MAX_TOKENS_INVALID, MAX_TOKENS_MIN, MAX_TOKENS_MAX);
        AssertParam.assertTrue(targetChars == null
                        || (targetChars >= KnowledgeChunkPolicy.MIN_TARGET_CHARS
                        && targetChars <= KnowledgeChunkPolicy.MAX_TARGET_CHARS),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_TARGET_INVALID,
                KnowledgeChunkPolicy.MIN_TARGET_CHARS, KnowledgeChunkPolicy.MAX_TARGET_CHARS);
        AssertParam.assertTrue(maxChars == null
                        || (maxChars >= KnowledgeChunkPolicy.MIN_MAX_CHARS
                        && maxChars <= KnowledgeChunkPolicy.MAX_MAX_CHARS),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_INVALID,
                KnowledgeChunkPolicy.MIN_MAX_CHARS, KnowledgeChunkPolicy.MAX_MAX_CHARS);
        AssertParam.assertTrue(overlapChars == null
                        || (overlapChars >= KnowledgeChunkPolicy.MIN_OVERLAP_CHARS
                        && overlapChars <= KnowledgeChunkPolicy.MAX_OVERLAP_CHARS),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_OVERLAP_INVALID,
                KnowledgeChunkPolicy.MIN_OVERLAP_CHARS, KnowledgeChunkPolicy.MAX_OVERLAP_CHARS);
        AssertParam.assertTrue(minChars == null
                        || (minChars >= KnowledgeChunkPolicy.MIN_MIN_CHARS
                        && minChars <= KnowledgeChunkPolicy.MAX_MIN_CHARS),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_MIN_INVALID,
                KnowledgeChunkPolicy.MIN_MIN_CHARS, KnowledgeChunkPolicy.MAX_MIN_CHARS);
        AssertParam.assertTrue(maxTokens == null || (targetChars == null && maxChars == null),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_TOKENS_CONFLICT);
        AssertParam.assertTrue(KnowledgeChunkPolicy.isValid(
                        KnowledgeChunkPolicy.resolve(targetChars, maxChars, overlapChars, minChars, maxTokens)),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID);
    }
}