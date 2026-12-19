package com.youyu.ai.domain.service.knowledge;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 pdb.jieba 分词后的查询词元拼成 PostgreSQL tsquery（OR，保召回）。
 * <p>
 * 词元来自数据库分词器，已过滤纯标点；这里再次只保留字母/数字/汉字，避免 tsquery 语法字符干扰。
 * 单字符词元加前缀匹配（如 {@code 退:*}），否则查询单字匹配不到文档里的多字词。
 */
public final class TsQueryBuilder {

    private TsQueryBuilder() {
    }

    public static String orQuery(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            if (token == null) {
                continue;
            }
            StringBuilder clean = new StringBuilder();
            token.codePoints().filter(Character::isLetterOrDigit).forEach(clean::appendCodePoint);
            if (clean.isEmpty()) {
                continue;
            }
            String text = clean.toString();
            if (text.codePointCount(0, text.length()) == 1) {
                text = text + ":*";
            }
            parts.add(text);
        }
        return String.join(" | ", parts);
    }
}