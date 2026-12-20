package com.youyu.ai.domain.service.normalize;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * 文本类文档公共工具：解码、二进制检测、围栏感知的按行映射 / 删除、有效字符统计。
 * 具体清洗规则拆在独立 {@link TextCleanStep} 中。
 */
final class TextNormalizeSupport {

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
     * 按行映射，跳过围栏代码块（``` / ~~~ 之间的行原样保留，围栏行本身也不动）。
     */
    static String mapLinesOutsideFences(String text, UnaryOperator<String> mapper) {
        String[] lines = text.split("\n", -1);
        boolean inFence = false;
        List<String> out = new ArrayList<>(lines.length);
        for (String line : lines) {
            String trimmed = line.trim();
            if (isFence(trimmed)) {
                inFence = !inFence;
                out.add(line);
            } else if (inFence) {
                out.add(line);
            } else {
                out.add(mapper.apply(line));
            }
        }
        return String.join("\n", out);
    }

    /**
     * 按行删除，跳过围栏代码块。
     */
    static String removeLinesOutsideFences(String text, Predicate<String> shouldRemove) {
        String[] lines = text.split("\n", -1);
        boolean inFence = false;
        List<String> out = new ArrayList<>(lines.length);
        for (String line : lines) {
            String trimmed = line.trim();
            if (isFence(trimmed)) {
                inFence = !inFence;
                out.add(line);
                continue;
            }
            if (!inFence && shouldRemove.test(line)) {
                continue;
            }
            out.add(line);
        }
        return String.join("\n", out);
    }

    static String stripTrailing(String line) {
        int end = line.length();
        while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        return line.substring(0, end);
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
