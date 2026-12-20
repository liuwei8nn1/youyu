package com.youyu.ai.domain.service.normalize;

import java.util.regex.Pattern;

/**
 * Markdown 行内清洗：图片丢弃、链接只留文字、HTML 标签去掉；代码围栏内原样保留。
 */
final class MarkdownInlineCleanStep implements TextCleanStep {

    private static final Pattern MD_IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");

    @Override
    public String name() {
        return "markdown-inline";
    }

    @Override
    public String apply(String text) {
        return TextNormalizeSupport.mapLinesOutsideFences(text, MarkdownInlineCleanStep::cleanLine);
    }

    private static String cleanLine(String line) {
        String result = MD_IMAGE.matcher(line).replaceAll("");
        result = MD_LINK.matcher(result).replaceAll("$1");
        return HTML_TAG.matcher(result).replaceAll("");
    }
}
