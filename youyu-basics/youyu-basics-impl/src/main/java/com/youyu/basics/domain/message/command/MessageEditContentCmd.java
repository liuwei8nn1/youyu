package com.youyu.basics.domain.message.command;

/**
 * 编辑消息内容类字段的领域写命令（record）。
 * <p>
 * 草稿与已发布均可改内容类字段；撤回后不可改（由领域方法校验）。
 */
public record MessageEditContentCmd(
        Integer category,
        String title,
        String content,
        Integer actionType,
        String linkUrl,
        java.time.LocalDateTime expireTime,
        Integer pinned
) {
}
