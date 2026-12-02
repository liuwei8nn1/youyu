package com.youyu.basics.domain.message.command;

import java.util.List;

/**
 * 编辑消息受众字段的领域写命令（record）。
 * <p>
 * 受众一旦发布即生效，只有草稿可改（由领域方法校验）。
 */
public record MessageEditAudienceCmd(
        Integer audienceType,
        List<String> audienceValue
) {
}
