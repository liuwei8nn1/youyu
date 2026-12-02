package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息来源类型。
 */
@Getter
public enum SourceType implements ValueEnum<SourceType, Integer> {

    /** 运营发送：管理端 / 商户后台人工创建 */
    MANUAL(1, "运营发送"),

    /** 系统产生：业务服务按事件自动生成（本期不实现，位先留） */
    SYSTEM(2, "系统产生");

    private final Integer value;
    private final String label;

    SourceType(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final SourceType[] CACHE = values();

    public static SourceType of(Integer value) {
        for (SourceType sourceType : CACHE) {
            if (sourceType.value.equals(value)) {
                return sourceType;
            }
        }
        return null;
    }
}
