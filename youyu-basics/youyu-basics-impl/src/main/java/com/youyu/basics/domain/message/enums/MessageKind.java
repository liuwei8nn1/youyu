package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息类型。
 * <p>
 * value 由本服务自定、数量封闭，持久化为 SMALLINT；label 供管理端下拉与列表直出。
 * <ul>
 *   <li>{@link #NOTICE} 公告：面向范围的广播，无指定人名单</li>
 *   <li>{@link #MESSAGE} 站内信：消息，可指定角色 / 商户 / 人员</li>
 * </ul>
 */
@Getter
public enum MessageKind implements ValueEnum<MessageKind, Integer> {

    /** 公告：面向范围的广播 */
    NOTICE(1, "公告"),

    /** 站内信：消息，可指定接收范围 */
    MESSAGE(2, "站内信");

    private final Integer value;
    private final String label;

    MessageKind(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final MessageKind[] CACHE = values();

    public static MessageKind of(Integer value) {
        for (MessageKind kind : CACHE) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        return null;
    }
}
