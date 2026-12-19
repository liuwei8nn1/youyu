package com.youyu.ai.domain.service.normalize;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 文本类文档公共清洗工具：解码、二进制检测、页码/页眉清洗、换行压缩、Markdown 行内清洗。
 */
final class TextNormalizeSupport {

    /** 独立成行的页码：第 3 页 / 3 / 12 / - 3 - */
    private static final Pattern PAGE_NUMBER = Pattern.compile("^\\s*(第?\\s*[-—]?\\s*\\d+\\s*页?\\s*[-—]?|\\d+\\s*/\\s*\\d+)\\s*$");

    private static final Pattern MD_IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");

    private TextNormalizeSupport() {
    }

    /**
     * 严格解码：失败抛异常（不产生替换字符）。
     */
    static String decodeStrict(byte[] bytes, Charset charset) throws CharacterCodingException {
        String text = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    static String decodeUtf8OrGbk(byte[] bytes) throws CharacterCodingException {
        try {
            return decodeStrict(bytes, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return decodeStrict(bytes, Charset.forName("GBK"));
        }
    }

    /**
     * 拒绝二进制内容：含 NUL，或控制字符占比超过 1%。
     */
    static boolean looksBinary(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        int control = 0;
        int total = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            total++;
            if (cp == 0) {
                return true;
            }
            if (cp < 0x20 && cp != '\n' && cp != '\r' && cp != '\t' || cp == 0x7F) {
                control++;
            }
        }
        return total > 0 && control * 100 > total;
    }

    /**
     * 通用行清洗：换行统一、去行尾空白、去页码行、去重复页眉、压连续空行。
     */
    static String cleanLines(String text, boolean removeRepeatedHeader) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] rawLines = normalized.split("\n", -1);
        List<String> lines = new ArrayList<>(rawLines.length);
        for (String raw : rawLines) {
            String line = stripTrailing(raw);
            if (PAGE_NUMBER.matcher(line).matches()) {
                continue;
            }
            lines.add(line);
        }
        if (removeRepeatedHeader) {
            Map<String, Integer> counts = new HashMap<>();
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && trimmed.length() < 30) {
                    counts.merge(trimmed, 1, Integer::sum);
                }
            }
            lines.removeIf(line -> {
                String trimmed = line.trim();
                return !trimmed.isEmpty() && trimmed.length() < 30 && counts.getOrDefault(trimmed, 0) >= 3;
            });
        }
        StringBuilder out = new StringBuilder(text.length());
        int blank = 0;
        for (String line : lines) {
            if (line.isBlank()) {
                blank++;
                if (blank <= 1 && out.length() > 0) {
                    out.append('\n');
                }
                continue;
            }
            blank = 0;
            out.append(line).append('\n');
        }
        return out.toString().trim();
    }

    private static String stripTrailing(String line) {
        int end = line.length();
        while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        return line.substring(0, end);
    }

    /**
     * 行内清洗：图片丢弃、链接留文字、HTML 标签去掉（不用于代码块内）。
     */
    static String cleanInline(String line) {
        String result = MD_IMAGE.matcher(line).replaceAll("");
        result = MD_LINK.matcher(result).replaceAll("$1");
        result = HTML_TAG.matcher(result).replaceAll("");
        return result;
    }

    /** 有效字符数：去空白后的码点数 */
    static int countEffectiveChars(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isWhitespace(cp)) {
                count++;
            }
        }
        return count;
    }

    static boolean isFence(String trimmed) {
        return trimmed.startsWith("```") || trimmed.startsWith("~~~");
    }
}