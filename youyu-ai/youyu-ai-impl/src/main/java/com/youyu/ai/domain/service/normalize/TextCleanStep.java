package com.youyu.ai.domain.service.normalize;

/**
 * 文本清洗步骤（单一职责）：每个步骤只做一件事，由 {@link TextCleanPipeline} 按顺序组合。
 * <p>
 * 新增清洗能力（如特定格式噪声清理）只需新增一个步骤类并加到对应 Pipeline，不改已有步骤与 Normalizer。
 */
public interface TextCleanStep {

    /** 步骤名（日志 / 排查用） */
    String name();

    /** 对全文做一次清洗，返回值作为下一步的输入 */
    String apply(String text);
}
