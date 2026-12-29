package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 知识库检索调试请求（管理端验收工具）。
 */
@Data
@CheckForm
public class KnowledgeDebugRequest implements Form, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户输入的词或整句，必填，最长 500 字 */
    private String query;

    /** 检索方式（必填）：LEXICAL 词项 / VECTOR 向量 / HYBRID 混合（RRF） */
    private String mode;

    /** BM25 / TS_RANK，可空；两者都用数据库 pdb.jieba 分词，仅调试台用于对比词项策略，空则用检索调优配置默认值 */
    private String lexicalStrategy;

    /** 向量通道 TopK，可空；空则用检索调优配置默认值 */
    private Integer vectorTopK;

    /** 词项通道 TopK，可空；空则用检索调优配置默认值 */
    private Integer lexicalTopK;

    /** 融合 TopK，可空；空则用检索调优配置默认值 */
    private Integer fusionTopK;

    /** 向量最大距离，可空；空则用检索调优配置默认值，仅 VECTOR / HYBRID 生效 */
    private Double maxDistance;

    /** 资料 ID，可空；传了只在该资料的切片内检索 */
    private Long docId;

    /** 知识库 ID，可空；传了只在该知识库的切片内检索 */
    private Long kbId;

    @Override
    public void validate() {
        AssertParam.assertTrue(query != null && !query.isBlank(), AiI18nKey.AI_KNOWLEDGE_QUERY_REQUIRED);
        AssertParam.assertTrue(query == null || query.length() <= 500, AiI18nKey.AI_KNOWLEDGE_QUERY_TOO_LONG, 500);
        AssertParam.assertTrue(mode != null && !mode.isBlank(), AiI18nKey.AI_KNOWLEDGE_MODE_INVALID);
    }
}