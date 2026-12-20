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
 * 纯文本归一化器：UTF-8（去 BOM）优先、失败回退 GBK；乱码 / 解码失败 → PARSE_FAILED。
 * <p>
 * 先走通用清洗流水线（换行 / 不可见字符 / 全角结构字符 / 页码 / 重复页眉 / 空行），再把
 * {@code #} 开头行与常见编号标题（第X章 / 一、）转成 Markdown 标题；其余按正文，转成 Markdown 后交给统一切块器。
 */
@Slf4j
@Component
public class TxtDocumentNormalizer implements DocumentNormalizer {

    private static final Pattern HASH_HEADING = Pattern.compile("^(#{1,6})\\s*(.*)$");
    private static final Pattern CHAPTER_HEADING = Pattern.compile("^第[一二三四五六七八九十百零〇0-9]+[章节部分条]\\s*.*$");
    private static final Pattern CN_ORDER_HEADING = Pattern.compile("^[一二三四五六七八九十]+、\\s*.*$");

    /** TXT 通用清洗流水线：顺序即执行顺序 */
    private static final TextCleanPipeline CLEAN_PIPELINE = new TextCleanPipeline(
            new NewlineCleanStep(),
            new InvisibleCharCleanStep(),
            new FullWidthCharCleanStep(),
            new PageNumberCleanStep(),
            new RepeatedHeaderCleanStep(),
            new BlankLineCleanStep());

    @Override
    public String extension() {
        return "txt";
    }

    @Override
    public NormalizedDocument normalize(byte[] bytes, String title) {
        if (bytes == null || bytes.length == 0) {
            return new NormalizedDocument("", 0);
        }
        String decoded;
        try {
            decoded = TextNormalizeSupport.decodeUtf8OrGbk(bytes);
        } catch (CharacterCodingException e) {
            log.warn("TXT 文件编码无法识别: title={}", title, e);
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED, "TXT decode failed", e);
        }
        if (TextNormalizeSupport.looksBinary(decoded)) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED, "TXT contains binary content");
        }
        String cleaned = CLEAN_PIPELINE.apply(decoded);
        String[] lines = cleaned.split("\n", -1);
        List<String> out = new ArrayList<>(lines.length);
        for (String raw : lines) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                out.add("");
                continue;
            }
            Matcher hash = HASH_HEADING.matcher(trimmed);
            if (hash.matches() && !hash.group(2).isBlank()) {
                out.add("#".repeat(Math.min(hash.group(1).length(), 3)) + " " + hash.group(2).trim());
                continue;
            }
            if (CHAPTER_HEADING.matcher(trimmed).matches() || CN_ORDER_HEADING.matcher(trimmed).matches()) {
                out.add("## " + trimmed);
                continue;
            }
            out.add(raw);
        }
        String markdown = String.join("\n", out).trim();
        return new NormalizedDocument(markdown, TextNormalizeSupport.countEffectiveChars(markdown));
    }
}
