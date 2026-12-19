package com.youyu.ai.domain.service.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CJK bigram 与英文/数字词元提取（写切片与检索 query 共用同一实现，纯函数）。
 * <p>
 * 规则：连续 CJK 字符按相邻 2 字滑窗生成 bigram，孤立单字单独成词；
 * 连续字母/数字整词小写保留（长度 ≥ 2）；其余字符（含标点）切分词元，
 * 因此不会产生「标点两侧跨词」的 bigram。词元按出现顺序去重。
 */
public final class CjkBigram {

    /** 查询侧词元上限，避免超长输入拼出巨型 tsquery */
    public static final int MAX_QUERY_TOKENS = 200;

    private CjkBigram() {
    }

    /**
     * 文档侧词元（切片写入 {@code content_bigram}）。
     */
    public static List<String> tokens(String text) {
        return extract(text, Integer.MAX_VALUE);
    }

    /**
     * 查询侧词元：与文档侧同规则，去重后截断到 200 个。
     */
    public static List<String> queryTokens(String text) {
        return extract(text, MAX_QUERY_TOKENS);
    }

    /**
     * 切片词项来源 = {@code section_path + "\n" + 正文}，空格连接。
     */
    public static String bigramText(String sectionPath, String content) {
        String source = (sectionPath == null || sectionPath.isBlank())
                ? content
                : sectionPath + "\n" + content;
        return String.join(" ", tokens(source));
    }

    /**
     * 查询文本 → to_tsquery 字符串（OR 连接，词元只含 CJK / 字母 / 数字，无需转义）。
     * 单个汉字的查询词元加 {@code :*} 前缀匹配，否则永远匹配不到文档侧的 2 字 bigram。
     */
    public static String toTsQuery(List<String> queryTokens) {
        if (queryTokens == null || queryTokens.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String token : queryTokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" | ");
            }
            if (token.codePointCount(0, token.length()) == 1 && isHan(token.codePointAt(0))) {
                sb.append(token).append(":*");
            } else {
                sb.append(token);
            }
        }
        return sb.toString();
    }

    private static List<String> extract(String text, int limit) {
        Set<String> result = new LinkedHashSet<>();
        if (text == null || text.isEmpty()) {
            return new ArrayList<>();
        }
        StringBuilder hanRun = new StringBuilder();
        StringBuilder wordRun = new StringBuilder();
        int offset = 0;
        while (offset < text.length() && result.size() < limit) {
            int cp = text.codePointAt(offset);
            offset += Character.charCount(cp);
            if (isHan(cp)) {
                flushWord(wordRun, result, limit);
                if (hanRun.length() > 0 && !isHan(hanRun.codePointBefore(hanRun.length()))) {
                    flushHan(hanRun, result, limit);
                }
                hanRun.appendCodePoint(cp);
            } else if (Character.isLetterOrDigit(cp)) {
                flushHan(hanRun, result, limit);
                wordRun.appendCodePoint(cp);
            } else {
                flushHan(hanRun, result, limit);
                flushWord(wordRun, result, limit);
                if (result.size() >= limit) {
                    break;
                }
            }
        }
        flushHan(hanRun, result, limit);
        flushWord(wordRun, result, limit);
        return new ArrayList<>(result);
    }

    private static void flushHan(StringBuilder run, Set<String> result, int limit) {
        if (run.isEmpty() || result.size() >= limit) {
            run.setLength(0);
            return;
        }
        int[] cps = run.codePoints().toArray();
        run.setLength(0);
        if (cps.length == 1) {
            result.add(new String(cps, 0, 1));
            return;
        }
        for (int i = 0; i + 1 < cps.length && result.size() < limit; i++) {
            result.add(new String(cps, i, 2));
        }
    }

    private static void flushWord(StringBuilder run, Set<String> result, int limit) {
        if (run.isEmpty() || result.size() >= limit) {
            run.setLength(0);
            return;
        }
        String word = run.toString().toLowerCase(Locale.ROOT);
        run.setLength(0);
        if (word.codePointCount(0, word.length()) >= 2) {
            result.add(word);
        }
    }

    private static boolean isHan(int cp) {
        return Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN;
    }
}