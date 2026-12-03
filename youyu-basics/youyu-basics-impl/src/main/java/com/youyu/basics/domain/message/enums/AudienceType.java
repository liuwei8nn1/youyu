package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息受众类型。
 * <p>
 * 受众判定逻辑：{@code 1/2/3} 走规则匹配（应用层按 UserInfo 判定），
 * {@code 4} 走 {@code yy_message_audience} 名单（SQL EXISTS），
 * {@code 5} 依赖未来「关注店铺」关系（本期无数据，恒不命中，位先留）。
 */
@Getter
public enum AudienceType implements ValueEnum<AudienceType, Integer> {

    /** 范围内全体：目标用户类型下的所有用户 */
    ALL(1, "全体"),

    /** 指定角色：audience_value 存角色 <b>ID</b> 列表（role_code 只在商户内唯一，按编码会跨店命中） */
    ROLE(2, "指定角色"),

    /** 指定商户：audience_value 存商户 ID 列表（仅平台向商户员工发送） */
    MERCHANT(3, "指定商户"),

    /** 指定人员：名单落在 yy_message_audience */
    PERSON(4, "指定人员"),

    /** 本店关注者：商户发本店顾客（关注功能落地后启用） */
    FOLLOWER(5, "本店关注者");

    private final Integer value;
    private final String label;

    AudienceType(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final AudienceType[] CACHE = values();

    public static AudienceType of(Integer value) {
        for (AudienceType audienceType : CACHE) {
            if (audienceType.value.equals(value)) {
                return audienceType;
            }
        }
        return null;
    }
}
