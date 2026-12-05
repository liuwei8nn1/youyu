package com.youyu.common.enums;

import lombok.Getter;

/**
 * 支持 MQ 运维（补偿 / 死信）的服务列表。
 * <p>
 * <b>value 是网关路由前缀</b>（前端拼接口用 {@code /api/{value}/mq-compensation/*}
 * 或 {@code /api/{value}/mq-dead-letter/*}），不是 Nacos 的 {@code spring.application.name}；
 * 后者由各服务在落库/查询时自动使用，不通过参数传递。
 * <p>
 * 登记所有暴露 MQ 运维入口的业务服务；没有 MQ 发送的服务统计恒为 0，
 * 但保持下拉与各服务入口一致。前端下拉通过
 * {@code /api/auth/common/enums?types=mqCompensationService} 获取。
 */
@Getter
public enum MqCompensationService implements ValueEnum<MqCompensationService, String> {

    /** 认证服务（网关前缀 /api/auth） */
    AUTH("auth", "认证服务"),

    /** 用户服务（网关前缀 /api/user） */
    USER("user", "用户服务"),

    /** 商品服务（网关前缀 /api/product） */
    PRODUCT("product", "商品服务"),

    /** 订单服务（网关前缀 /api/orders） */
    ORDERS("orders", "订单服务"),

    /** 秒杀服务（网关前缀 /api/seckill） */
    SECKILL("seckill", "秒杀服务"),

    /** AI 服务（网关前缀 /api/ai） */
    AI("ai", "AI 服务"),

    /** 基础服务（网关前缀 /api/basics） */
    BASICS("basics", "基础服务");

    private final String value;
    private final String description;

    public static final MqCompensationService[] CACHE = values();

    MqCompensationService(String value, String description) {
        this.value = value;
        this.description = description;
    }

    @Override
    public String getLabel() {
        return description;
    }

    /**
     * 按网关前缀取枚举，未匹配返回 null。
     */
    public static MqCompensationService of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return ValueEnum.of(MqCompensationService.class, value.trim().toLowerCase());
    }
}
