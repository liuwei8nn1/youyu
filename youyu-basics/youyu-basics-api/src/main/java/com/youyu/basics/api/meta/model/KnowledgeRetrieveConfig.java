package com.youyu.basics.api.meta.model;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.api.meta.MetaValue;
import com.youyu.common.exception.ClientFaultException;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 知识库检索调优配置值（平台默认层 {@code merchant_id = -1}，{@code domain = ai}）。
 * <p>
 * 落在 {@code yy_meta}，后台「平台运营 → 默认配置」可改，改完走缓存同步即时生效，不需要重启服务；
 * 未配置或读取失败时调用方回落到本类默认值。
 * <p>
 * 示例 JSON：
 * <pre>{@code
 * {
 *   "vectorTopK": 20,
 *   "lexicalTopK": 20,
 *   "fusionTopK": 8,
 *   "vectorMaxDistance": 0.35,
 *   "maxPerDoc": 3,
 *   "maxContextChars": 3000,
 *   "stopwords": ["的", "了", "吗"]
 * }
 * }</pre>
 */
@Data
public class KnowledgeRetrieveConfig implements MetaValue {

    public static final int MIN_TOP_K = 1;
    public static final int MAX_TOP_K = 50;
    public static final double MIN_DISTANCE = 0.0;
    public static final double MAX_DISTANCE = 2.0;
    public static final int MIN_MAX_PER_DOC = 1;
    public static final int MAX_MAX_PER_DOC = 10;
    public static final int MIN_CONTEXT_CHARS = 200;
    public static final int MAX_CONTEXT_CHARS = 20_000;
    public static final int MAX_STOPWORDS = 500;
    public static final int MAX_STOPWORD_CHARS = 32;

    /** 词项查询停用词默认表（忽略大小写）：只过滤虚词 / 疑问词，有意义单字（如「退」）保留 */
    public static final List<String> DEFAULT_STOPWORDS = List.of(
            "的", "了", "吗", "呢", "吧", "啊", "呀", "哦", "嗯", "和", "与", "及", "或",
            "在", "是", "就", "都", "也", "还", "被", "把", "对", "于", "为", "以", "而", "其",
            "这", "那", "个", "们", "我", "你", "他", "她", "它", "我们", "你们", "他们",
            "怎么", "如何", "什么", "哪些", "哪里", "是否", "能否", "请问", "一下", "这个", "那个");

    /** 向量通道 TopK */
    private Integer vectorTopK = 20;

    /** 词项通道 TopK */
    private Integer lexicalTopK = 20;

    /** RRF 融合后保留条数 */
    private Integer fusionTopK = 8;

    /** 向量通道最大余弦距离（占位值，阶段三用评测集校准） */
    private Double vectorMaxDistance = 0.35;

    /** 最终注入片段：单资料最多条数 */
    private Integer maxPerDoc = 3;

    /** 最终注入片段：总字符预算 */
    private Integer maxContextChars = 3000;

    /** 词项查询停用词（忽略大小写） */
    private List<String> stopwords = new ArrayList<>(DEFAULT_STOPWORDS);

    @Override
    public void validate() {
        requireTopK(vectorTopK, "vectorTopK");
        requireTopK(lexicalTopK, "lexicalTopK");
        requireTopK(fusionTopK, "fusionTopK");
        if (vectorMaxDistance == null || vectorMaxDistance < MIN_DISTANCE || vectorMaxDistance > MAX_DISTANCE) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_DISTANCE_INVALID);
        }
        if (maxPerDoc == null || maxPerDoc < MIN_MAX_PER_DOC || maxPerDoc > MAX_MAX_PER_DOC) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_MAX_PER_DOC_INVALID,
                    MIN_MAX_PER_DOC, MAX_MAX_PER_DOC);
        }
        if (maxContextChars == null || maxContextChars < MIN_CONTEXT_CHARS
                || maxContextChars > MAX_CONTEXT_CHARS) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_CONTEXT_CHARS_INVALID,
                    MIN_CONTEXT_CHARS, MAX_CONTEXT_CHARS);
        }
        if (stopwords == null || stopwords.size() > MAX_STOPWORDS) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_STOPWORDS_INVALID,
                    MAX_STOPWORD_CHARS, MAX_STOPWORDS);
        }
        for (String word : stopwords) {
            if (word == null || word.isBlank() || word.length() > MAX_STOPWORD_CHARS) {
                throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_STOPWORDS_INVALID,
                        MAX_STOPWORD_CHARS, MAX_STOPWORDS);
            }
        }
    }

    private static void requireTopK(Integer value, String field) {
        if (value == null || value < MIN_TOP_K || value > MAX_TOP_K) {
            throw ClientFaultException.of(BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_TOPK_INVALID,
                    field, MIN_TOP_K, MAX_TOP_K);
        }
    }
}
