package com.youyu.ai.domain.service.normalize;

import java.util.List;

/**
 * 文本清洗流水线：按构造顺序依次执行 {@link TextCleanStep}。
 */
public final class TextCleanPipeline {

    private final List<TextCleanStep> steps;

    public TextCleanPipeline(TextCleanStep... steps) {
        this.steps = List.of(steps);
    }

    public String apply(String text) {
        String current = text;
        for (TextCleanStep step : steps) {
            current = step.apply(current);
        }
        return current;
    }
}
