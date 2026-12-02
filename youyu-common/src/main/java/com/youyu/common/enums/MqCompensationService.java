package com.youyu.common.enums;

import lombok.Getter;

/**
 * 支持 MQ 补偿运维的服务列表。
 * <p>
 * <b>value 是网关路由前缀</b>（前端拼接口用 {@code /api/{value}/mq-compensation/*}），
 * 不是 Nacos 的 {@code spring.application.name}；后者由各服务在落库/查询时自动使用，
 * 不通过参数传递。
 * <p>
 * 只登记真正使用 MQ 的服务；新增服务接入补偿功能时，在这里加一项即可，
 * 前端下拉通过 {@code /api/auth/common/enums?types=mqCompensationService} 获取。
 */
@Getter
public enum MqCompensationService implements ValueEnum<MqCompensationService, String> {

    /** 订单服务（网关前缀 /api/orders） */
    ORDERS("orders", "订单服务"),

    /** 秒杀服务（网关前缀 /api/seckill） */
    SECKILL("seckill", "秒杀服务");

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
