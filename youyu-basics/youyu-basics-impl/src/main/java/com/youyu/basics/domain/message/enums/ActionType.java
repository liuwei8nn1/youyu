package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息点击后的打开动作。
 */
@Getter
public enum ActionType implements ValueEnum<ActionType, Integer> {

    /** 仅查看：点开详情页阅读 */
    VIEW(1, "仅查看"),

    /** 跳转：点开后跳转 link_url */
    LINK(2, "跳转"),

    /** 需确认：需用户回执确认（本期不实现，位先留） */
    CONFIRM(3, "需确认");

    private final Integer value;
    private final String label;

    ActionType(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final ActionType[] CACHE = values();

    public static ActionType of(Integer value) {
        for (ActionType actionType : CACHE) {
            if (actionType.value.equals(value)) {
                return actionType;
            }
        }
        return null;
    }
}
