package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息业务分类（仅做标签与用户端分组，不改变投递逻辑）。
 */
@Getter
public enum MessageCategory implements ValueEnum<MessageCategory, Integer> {

    /** 业务通知：订单、商品、秒杀等业务结果 */
    BUSINESS(1, "业务通知"),

    /** 系统通知：系统升级、维护、账号变更等 */
    SYSTEM(2, "系统通知"),

    /** 安全提醒：登录异常、改密、风控等 */
    SECURITY(3, "安全提醒"),

    /** 活动营销：促销、优惠券等 */
    PROMOTION(4, "活动营销"),

    /** 其他 */
    OTHER(9, "其他");

    private final Integer value;
    private final String label;

    MessageCategory(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final MessageCategory[] CACHE = values();

    public static MessageCategory of(Integer value) {
        for (MessageCategory category : CACHE) {
            if (category.value.equals(value)) {
                return category;
            }
        }
        return null;
    }
}
