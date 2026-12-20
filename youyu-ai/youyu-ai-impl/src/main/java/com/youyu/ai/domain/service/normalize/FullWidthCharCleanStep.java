package com.youyu.ai.domain.service.normalize;

/**
 * 全角字符保守归一：只转换会影响 Markdown 结构识别或词元匹配的字符（全角 ＃ ｜ ＞ 等结构性符号 + 全角字母数字）。
 * <p>
 * 有意不一刀切做 NFKC / 不转换中文标点（，。！？：；（）等）：检索时纯标点会被 jieba 过滤，宽度不影响召回，
 * 保留中文标点可维持预览可读性。
 */
final class FullWidthCharCleanStep implements TextCleanStep {

    private static final String STRUCTURAL_FULL_WIDTH = "＃｜＞＜＊－＝＋｀～＿";

    @Override
    public String name() {
        return "full-width-char";
    }

    @Override
    public String apply(String text) {
        return TextNormalizeSupport.mapLinesOutsideFences(text, FullWidthCharCleanStep::cleanLine);
    }

    private static String cleanLine(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (STRUCTURAL_FULL_WIDTH.indexOf(ch) >= 0 || isFullWidthAlnum(ch)) {
                sb.append((char) (ch - 0xFEE0));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static boolean isFullWidthAlnum(char ch) {
        return (ch >= '０' && ch <= '９') || (ch >= 'Ａ' && ch <= 'Ｚ') || (ch >= 'ａ' && ch <= 'ｚ');
    }
}
