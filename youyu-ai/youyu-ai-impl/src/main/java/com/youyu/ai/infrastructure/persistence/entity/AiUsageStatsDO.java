package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * AI 用量日聚合持久化对象（派生数据，由 {@code yy_ai_call_record} 按天重算）。
 * <p>
 * 派生数据整段重算，继承 {@link BaseDO}（物理删除）；没有业务方直接写这张表。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_usage_stats")
public class AiUsageStatsDO extends BaseDO {

    public static final String USER_ID = "user_id";
    public static final String SCENE_CODE = "scene_code";
    public static final String STAT_DATE = "stat_date";
    public static final String COST_MICROS = "cost_micros";

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户 ID，0 = 匿名 */
    private Long userId;

    /** 场景编码 */
    private String sceneCode;

    /** 统计日期 */
    private LocalDate statDate;

    /** 调用次数 */
    private Integer callCount;

    /** 成功次数 */
    private Integer successCount;

    /** 失败次数 */
    private Integer failCount;

    /** 输入 token 合计 */
    private Integer promptTokens;

    /** 输出 token 合计 */
    private Integer completionTokens;

    /** token 合计 */
    private Integer totalTokens;

    /** 成本合计（微元） */
    private Long costMicros;

    /** 处理耗时合计（毫秒） */
    private Long totalProcessingTimeMs;
}
