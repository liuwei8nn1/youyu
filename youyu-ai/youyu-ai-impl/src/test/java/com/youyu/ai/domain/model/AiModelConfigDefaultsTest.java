package com.youyu.ai.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模型默认策略值测试：摘要触发阈值随上下文窗口推导，不再固定为过小的 1000；
 * 推导结果必须严格小于窗口，保证默认值能通过保存校验。
 */
class AiModelConfigDefaultsTest {

    @Test
    void defaultSummaryTriggerIsHalfOfContextWindow() {
        assertThat(AiModelConfig.DEFAULT_SUMMARY_TRIGGER_TOKENS).isEqualTo(16_000);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(32_000)).isEqualTo(16_000);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(131_072)).isEqualTo(65_536);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(128_000)).isEqualTo(64_000);
    }

    @Test
    void defaultSummaryTriggerHasMinimumFloor() {
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(4_096)).isEqualTo(2_048);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(2_048)).isEqualTo(1_024);
    }

    @Test
    void defaultSummaryTriggerAlwaysLessThanContextWindow() {
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(1_024)).isEqualTo(1_023);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(1_025)).isEqualTo(1_024);
        assertThat(AiModelConfig.defaultSummaryTriggerTokens(0)).isEqualTo(1);
        for (int window : new int[]{1_024, 1_025, 2_048, 4_096, 32_000, 200_000}) {
            assertThat(AiModelConfig.defaultSummaryTriggerTokens(window)).isLessThan(window);
        }
    }
}