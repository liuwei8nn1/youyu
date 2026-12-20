package com.youyu.ai.domain.service.normalize;

import java.util.regex.Pattern;

/**
 * 去掉独立成行的页码（如「第 3 页」「12」「- 3 -」「3/10」）；代码围栏内不动。
 */
final class PageNumberCleanStep implements TextCleanStep {

    /** 独立成行的页码：第 3 页 / 3 / 12 / - 3 - / 3/10 */
    private static final Pattern PAGE_NUMBER = Pattern.compile(
            "^\\s*(第?\\s*[-—]?\\s*\\d+\\s*页?\\s*[-—]?|\\d+\\s*/\\s*\\d+)\\s*$");

    @Override
    public String name() {
        return "page-number";
    }

    @Override
    public String apply(String text) {
        return TextNormalizeSupport.removeLinesOutsideFences(text,
                line -> PAGE_NUMBER.matcher(line).matches());
    }
}
