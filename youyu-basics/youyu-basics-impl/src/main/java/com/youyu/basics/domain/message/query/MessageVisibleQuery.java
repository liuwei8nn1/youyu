package com.youyu.basics.domain.message.query;

import java.util.List;

/**
 * 用户端「我的消息」可见性查询条件（领域层 record）。
 * <p>
 * 可见性全部下推到 SQL：状态 / 目标用户类型 / 发送方 / 时间窗口 / 受众匹配。
 * {@code merchantId} 可为 null（C 端顾客无商户归属），按 {@code sender_merchant_id IN (0, merchantId)} 处理；
 * {@code roles} 为当前用户角色 code 列表，用于 {@code audience_type=2} 的 JSON 交集匹配；
 * {@code sid} 用于 {@code audience_type=4} 的名单命中。
 */
public record MessageVisibleQuery(
        Integer userType,
        Long merchantId,
        Long sid,
        List<String> roles,
        Integer messageKind,
        Integer category
) {
}
