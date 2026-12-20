package com.youyu.ai.domain.service.normalize;

/**
 * 换行与行尾清洗：CRLF / CR 统一为 LF，去掉每行行尾空白。
 */
final class NewlineCleanStep implements TextCleanStep {

    @Override
    public String name() {
        return "newline";
    }

    @Override
    public String apply(String text) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            lines[i] = TextNormalizeSupport.stripTrailing(lines[i]);
        }
        return String.join("\n", lines);
    }
}
