package com.youyu.ai.domain.service.normalize;

import java.util.ArrayList;
import java.util.List;

/**
 * 空行压缩：去掉首尾空行，连续空行压成一个（最多保留一行空行分隔段落）；代码围栏内空行保持原样。
 */
final class BlankLineCleanStep implements TextCleanStep {

    @Override
    public String name() {
        return "blank-line";
    }

    @Override
    public String apply(String text) {
        String[] lines = text.split("\n", -1);
        List<String> out = new ArrayList<>(lines.length);
        boolean inFence = false;
        boolean previousBlank = true;
        for (String line : lines) {
            if (TextNormalizeSupport.isFence(line.trim())) {
                inFence = !inFence;
                out.add(line);
                previousBlank = false;
                continue;
            }
            if (inFence) {
                out.add(line);
                previousBlank = false;
                continue;
            }
            if (line.isBlank()) {
                if (!previousBlank) {
                    out.add("");
                    previousBlank = true;
                }
                continue;
            }
            out.add(line);
            previousBlank = false;
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return String.join("\n", out);
    }
}
