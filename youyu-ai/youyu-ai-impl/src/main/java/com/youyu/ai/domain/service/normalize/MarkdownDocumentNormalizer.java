package com.youyu.ai.domain.service.normalize;

import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 归一化器：UTF-8 去 BOM 严格解码、拒绝二进制、清洗行内 HTML/图片/链接，
 * 标题压到最多三级并把 {@code ===} / {@code ---} setext 标题转 ATX；代码围栏内的行原样保留。
 */
@Slf4j
@Component
public class MarkdownDocumentNormalizer implements DocumentNormalizer {

    private static final Pattern ATX = Pattern.compile("^(\\s*)(#{1,6})\\s*(.*)$");
    private static final Pattern SETEXT_EQ = Pattern.compile("^\\s*=+\\s*$");
    private static final Pattern SETEXT_DASH = Pattern.compile("^\\s*-{2,}\\s*$");
    private static final Pattern THEMATIC_BREAK = Pattern.compile("^\\s*([-*_])(\\s*\\1){2,}\\s*$");

    @Override
    public String extension() {
        return "md";
    }

    @Override
    public NormalizedDocument normalize(byte[] bytes, String title) {
        if (bytes == null || bytes.length == 0) {
            return new NormalizedDocument("", 0);
        }
        String decoded;
        try {
            decoded = TextNormalizeSupport.decodeStrict(bytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            log.warn("Markdown 文件不是合法 UTF-8: title={}", title, e);
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED, "Markdown decode failed", e);
        }
        if (TextNormalizeSupport.looksBinary(decoded)) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED, "Markdown contains binary content");
        }
        String cleaned = TextNormalizeSupport.cleanLines(decoded, false);
        String[] lines = cleaned.split("\n", -1);
        List<String> out = new ArrayList<>(lines.length);
        boolean inFence = false;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (TextNormalizeSupport.isFence(trimmed)) {
                inFence = !inFence;
                out.add(line);
                continue;
            }
            if (inFence) {
                out.add(line);
                continue;
            }
            // setext 标题：上一行非空，当前行为 === / ---
            if (!line.isBlank() && i + 1 < lines.length) {
                String next = lines[i + 1];
                if (SETEXT_EQ.matcher(next).matches() && !line.isBlank()) {
                    addHeading(out, line.trim(), 1);
                    i++;
                    continue;
                }
                if (SETEXT_DASH.matcher(next).matches() && !line.isBlank() && !THEMATIC_BREAK.matcher(line).matches()) {
                    addHeading(out, line.trim(), 2);
                    i++;
                    continue;
                }
            }
            Matcher atx = ATX.matcher(line);
            if (atx.matches()) {
                String text = TextNormalizeSupport.cleanInline(atx.group(3)).trim();
                int level = Math.min(atx.group(2).length(), 3);
                if (text.isEmpty()) {
                    continue;
                }
                out.add("#".repeat(level) + " " + text);
                continue;
            }
            String cleanedLine = TextNormalizeSupport.cleanInline(line);
            if (cleanedLine.isBlank() && !line.isBlank() && line.trim().startsWith("<")) {
                continue;
            }
            out.add(stripTrailing(cleanedLine));
        }
        String markdown = String.join("\n", out).trim();
        return new NormalizedDocument(markdown, TextNormalizeSupport.countEffectiveChars(markdown));
    }

    private static void addHeading(List<String> out, String text, int level) {
        String cleaned = TextNormalizeSupport.cleanInline(text).trim();
        if (!cleaned.isEmpty()) {
            out.add("#".repeat(Math.min(level, 3)) + " " + cleaned);
        }
    }

    private static String stripTrailing(String line) {
        int end = line.length();
        while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        return line.substring(0, end);
    }
}