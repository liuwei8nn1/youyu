package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.service.knowledge.KnowledgeChunkPolicy;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 修改资料切块参数并重新切块请求。
 * <p>
 * 四项参数全量填写，提交后覆盖该资料保存的有效参数；保留旧 {@code chunk_config_hash}，
 * 处理链路对比指纹不一致时用 raw_text（为空则回源文件）重切并重新向量化。
 */
@Data
@CheckForm
public class KnowledgeChunkConfigRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 资料 ID，必填 */
    private Long id;

    /** 单切片目标长度（字），必填；范围 50~2000，且不大于 maxChars */
    private Integer targetChars;

    /** 单切片最大长度（字），必填；范围 100~4000 */
    private Integer maxChars;

    /** 相邻切片重叠长度（字），必填；范围 0~500，且小于 targetChars */
    private Integer overlapChars;

    /** 末片合并最小长度（字），必填；范围 0~500，且不大于 targetChars */
    private Integer minChars;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, AiI18nKey.AI_KNOWLEDGE_DOC_ID_REQUIRED);
        AssertParam.assertTrue(targetChars != null && maxChars != null && overlapChars != null && minChars != null,
                AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_REQUIRED);
        AssertParam.assertTrue(targetChars >= KnowledgeChunkPolicy.MIN_TARGET_CHARS
                        && targetChars <= KnowledgeChunkPolicy.MAX_TARGET_CHARS,
                AiI18nKey.AI_KNOWLEDGE_CHUNK_TARGET_INVALID,
                KnowledgeChunkPolicy.MIN_TARGET_CHARS, KnowledgeChunkPolicy.MAX_TARGET_CHARS);
        AssertParam.assertTrue(maxChars >= KnowledgeChunkPolicy.MIN_MAX_CHARS
                        && maxChars <= KnowledgeChunkPolicy.MAX_MAX_CHARS,
                AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_INVALID,
                KnowledgeChunkPolicy.MIN_MAX_CHARS, KnowledgeChunkPolicy.MAX_MAX_CHARS);
        AssertParam.assertTrue(overlapChars >= KnowledgeChunkPolicy.MIN_OVERLAP_CHARS
                        && overlapChars <= KnowledgeChunkPolicy.MAX_OVERLAP_CHARS,
                AiI18nKey.AI_KNOWLEDGE_CHUNK_OVERLAP_INVALID,
                KnowledgeChunkPolicy.MIN_OVERLAP_CHARS, KnowledgeChunkPolicy.MAX_OVERLAP_CHARS);
        AssertParam.assertTrue(minChars >= KnowledgeChunkPolicy.MIN_MIN_CHARS
                        && minChars <= KnowledgeChunkPolicy.MAX_MIN_CHARS,
                AiI18nKey.AI_KNOWLEDGE_CHUNK_MIN_INVALID,
                KnowledgeChunkPolicy.MIN_MIN_CHARS, KnowledgeChunkPolicy.MAX_MIN_CHARS);
        AssertParam.assertTrue(KnowledgeChunkPolicy.isValid(
                        new KnowledgeChunkParams(targetChars, maxChars, overlapChars, minChars)),
                AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID);
    }
}
