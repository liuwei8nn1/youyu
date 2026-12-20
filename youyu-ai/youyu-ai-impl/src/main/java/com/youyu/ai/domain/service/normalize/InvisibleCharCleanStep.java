package com.youyu.ai.domain.service.normalize;

/**
 * 不可见字符清洗：去掉 BOM / 零宽字符 / 软连字符，全角空格与不换行空格统一为普通空格；代码围栏内不动。
 */
final class InvisibleCharCleanStep implements TextCleanStep {

    private static final String INVISIBLE = "\uFEFF\u200B\u200C\u200D\u2060\u00AD";

    @Override
    public String name() {
        return "invisible-char";
    }

    @Override
    public String apply(String text) {
        return TextNormalizeSupport.mapLinesOutsideFences(text, InvisibleCharCleanStep::cleanLine);
    }

    private static String cleanLine(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (INVISIBLE.indexOf(ch) >= 0) {
                continue;
            }
            if (ch == '\u00A0' || ch == '\u3000') {
                sb.append(' ');
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
