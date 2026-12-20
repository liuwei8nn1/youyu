package com.youyu.ai.domain.service.normalize;

import java.util.HashMap;
import java.util.Map;

/**
 * 去掉重复页眉：同一短行（去空白后 < 30 字）全文出现 ≥ 3 次即删除；代码围栏内不动。
 */
final class RepeatedHeaderCleanStep implements TextCleanStep {

    private static final int MAX_HEADER_LENGTH = 30;
    private static final int REPEAT_THRESHOLD = 3;

    @Override
    public String name() {
        return "repeated-header";
    }

    @Override
    public String apply(String text) {
        String[] lines = text.split("\n", -1);
        Map<String, Integer> counts = new HashMap<>();
        boolean inFence = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (TextNormalizeSupport.isFence(trimmed)) {
                inFence = !inFence;
                continue;
            }
            if (inFence) {
                continue;
            }
            if (!trimmed.isEmpty() && trimmed.length() < MAX_HEADER_LENGTH) {
                counts.merge(trimmed, 1, Integer::sum);
            }
        }
        return TextNormalizeSupport.removeLinesOutsideFences(text, line -> {
            String trimmed = line.trim();
            return !trimmed.isEmpty() && trimmed.length() < MAX_HEADER_LENGTH
                    && counts.getOrDefault(trimmed, 0) >= REPEAT_THRESHOLD;
        });
    }
}
