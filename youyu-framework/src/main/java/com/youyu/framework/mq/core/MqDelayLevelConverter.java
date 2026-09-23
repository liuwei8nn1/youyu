package com.youyu.framework.mq.core;

/**
 * RocketMQ 延时级别 → 毫秒转换器。
 * <p>
 * RocketMQ 内置 18 个延时级别，仅支持离散级别，不支持任意毫秒：
 * <pre>
 *  1 = 1s,  2 = 5s,  3 = 10s, 4 = 30s,
 *  5 = 1m,  6 = 2m,  7 = 3m,  8 = 4m,
 *  9 = 5m, 10 = 6m, 11 = 7m, 12 = 8m,
 * 13 = 9m, 14 = 10m, 15 = 20m, 16 = 30m,
 * 17 = 1h, 18 = 2h
 * </pre>
 */
public final class MqDelayLevelConverter {

    /** 每个级别对应的毫秒值，下标 0 不用（级别从 1 开始） */
    private static final long[] LEVEL_TO_MILLIS = {
            0L,                         // 0 占位，不用
            1_000L,                     // 1  = 1s
            5_000L,                     // 2  = 5s
            10_000L,                    // 3  = 10s
            30_000L,                    // 4  = 30s
            60_000L,                    // 5  = 1m
            2L * 60_000L,               // 6  = 2m
            3L * 60_000L,               // 7  = 3m
            4L * 60_000L,               // 8  = 4m
            5L * 60_000L,               // 9  = 5m
            6L * 60_000L,               // 10 = 6m
            7L * 60_000L,               // 11 = 7m
            8L * 60_000L,               // 12 = 8m
            9L * 60_000L,               // 13 = 9m
            10L * 60_000L,              // 14 = 10m
            20L * 60_000L,              // 15 = 20m
            30L * 60_000L,              // 16 = 30m
            60L * 60_000L,              // 17 = 1h
            2L * 60L * 60_000L          // 18 = 2h
    };

    private MqDelayLevelConverter() {
    }

    /**
     * 将 RocketMQ 延时级别（1-18）转换为毫秒。
     *
     * @param level RocketMQ 延时级别（1-18）
     * @return 对应毫秒数
     * @throws IllegalArgumentException level 不在 1-18 范围内
     */
    public static long toMillis(int level) {
        if (level < 1 || level > 18) {
            throw new IllegalArgumentException(
                    "RocketMQ delay level must be in [1, 18], got: " + level);
        }
        return LEVEL_TO_MILLIS[level];
    }
}
