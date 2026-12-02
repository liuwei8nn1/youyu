package com.youyu.basics.domain.message.enums;

import com.youyu.common.enums.ValueEnum;
import lombok.Getter;

/**
 * 消息状态（生命周期：草稿 → 已发布 → 已撤回）。
 */
@Getter
public enum MessageStatus implements ValueEnum<MessageStatus, Integer> {

    /** 草稿：仅平台内部可见，可编辑、可物理删除 */
    DRAFT(0, "草稿"),

    /** 已发布：对目标受众可见，可撤回，不可物理删除 */
    PUBLISHED(1, "已发布"),

    /** 已撤回：目标受众不再可见，仅留存审计 */
    WITHDRAWN(2, "已撤回");

    private final Integer value;
    private final String label;

    MessageStatus(Integer value, String label) {
        this.value = value;
        this.label = label;
    }

    public static final MessageStatus[] CACHE = values();

    public static MessageStatus of(Integer value) {
        for (MessageStatus status : CACHE) {
            if (status.value.equals(value)) {
                return status;
            }
        }
        return null;
    }
}
