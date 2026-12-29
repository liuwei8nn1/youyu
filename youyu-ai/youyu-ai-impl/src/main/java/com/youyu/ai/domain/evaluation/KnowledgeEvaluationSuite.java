package com.youyu.ai.domain.evaluation;

import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.common.util.JacksonJsonUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 固定资料、稳定证据标注与评分辅助规则；用例按章节 + 原文片语描述证据，不把数据库切片 ID 当金标准。
 * <p>
 * 属于可复用的评测核心：管理端后台评测、本地 CLI 回归和后续生产抽样评估都使用同一份用例模型与校验规则。
 */
public record KnowledgeEvaluationSuite(String version, String source, String sourceSha256, List<Case> cases) {

    /** 内置用例版本清单；新增内置文件时在这里登记，防止通过版本号路径穿越读任意资源。 */
    public static final List<String> BUILTIN_VERSIONS = List.of("policy-v1");

    /**
     * 精确从 classpath 读取内置用例并校验；版本号必须命中 {@link #BUILTIN_VERSIONS}。
     */
    public static KnowledgeEvaluationSuite loadBuiltin(String version) {
        if (version == null || !BUILTIN_VERSIONS.contains(version)) {
            throw new IllegalArgumentException("Unknown built-in evaluation suite: " + version);
        }
        try (InputStream input = KnowledgeEvaluationSuite.class
                .getResourceAsStream("/knowledge-eval/" + version + ".json")) {
            if (input == null) {
                throw new IllegalStateException("Missing built-in evaluation suite: " + version);
            }
            return fromJson(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read built-in evaluation suite: " + version, e);
        }
    }

    /**
     * 解析并完整校验自定义 JSON；任何元数据、证据、正则不合法都在启动评测前直接拒绝。
     */
    public static KnowledgeEvaluationSuite fromJson(String json) {
        KnowledgeEvaluationSuite suite = JacksonJsonUtil.fromJson(json, KnowledgeEvaluationSuite.class);
        if (suite == null) {
            throw new IllegalStateException("Empty evaluation suite");
        }
        suite.validate();
        return suite;
    }

    /** 启动评测前一次校验完所有用例，避免写错正则或漏证据跑到一半才失败。 */
    public void validate() {
        if (version == null || version.isBlank() || source == null || source.isBlank()
                || sourceSha256 == null || !sourceSha256.matches("[a-f0-9]{64}")
                || cases == null || cases.isEmpty()) {
            throw new IllegalStateException("Invalid evaluation suite metadata");
        }
        var ids = new HashSet<String>();
        for (var item : cases) {
            if (item == null || item.id() == null || !item.id().matches("[a-z0-9-]+") || !ids.add(item.id())
                    || item.question() == null || item.question().isBlank()
                    || item.history() == null || item.evidence() == null || item.answerPatterns() == null
                    || item.forbiddenPatterns() == null || item.expectedIntents() == null
                    || item.expectedIntents().isEmpty()
                    || !List.of("ANSWER", "REFUSE", "GENERAL").contains(item.expectation())) {
                throw new IllegalStateException("Invalid evaluation case: " + (item == null ? null : item.id()));
            }
            if ("ANSWER".equals(item.expectation()) && (!item.needRetrieval() || item.evidence().isEmpty())) {
                throw new IllegalStateException("Answerable policy case needs evidence: " + item.id());
            }
            for (var evidence : item.evidence()) {
                if (evidence == null || evidence.sections() == null || evidence.sections().isEmpty()
                        || evidence.quotes() == null || evidence.quotes().isEmpty()
                        || evidence.sections().stream().anyMatch(String::isBlank)
                        || evidence.quotes().stream().anyMatch(String::isBlank)) {
                    throw new IllegalStateException("Empty evidence annotation: " + item.id());
                }
            }
            for (var regex : item.answerPatterns()) {
                Pattern.compile(regex);
            }
            for (var regex : item.forbiddenPatterns()) {
                Pattern.compile(regex);
            }
        }
    }

    /** 规范化 JSON 既用于落库留痕，也用于计算用例指纹。 */
    public String canonicalJson() {
        return JacksonJsonUtil.toJson(this);
    }

    public String suiteSha256() {
        return sha256(canonicalJson());
    }

    public static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Case(String id, String category, String question, List<ChatHistoryTurn> history,
                       List<String> expectedIntents, boolean needRetrieval, String expectation,
                       List<Evidence> evidence, List<String> answerPatterns, List<String> forbiddenPatterns) {
    }

    /** sections 为可替代的章节；quotes 必须同时出现在同一证据片段中。多项 evidence 表示多个必需事实。 */
    public record Evidence(List<String> sections, List<String> quotes) {
    }
}