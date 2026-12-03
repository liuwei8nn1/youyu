package com.youyu.basics.domain.message.command;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建消息的领域写命令（record）。
 * <p>
 * 发送方三字段（sender_merchant_id / sender_id / sender_name）由应用层从登录上下文补齐，
 * 不进入领域命令；audienceValue 用领域语义（角色 <b>ID</b> / 商户 ID 列表）。
 */
public record MessageCreateCmd(
        Integer messageKind,
        Integer category,
        String title,
        String content,
        Integer targetUserType,
        Integer audienceType,
        List<String> audienceValue,
        Integer actionType,
        String linkUrl,
        String bizType,
        String bizId,
        String idempotentKey,
        Integer pinned,
        LocalDateTime expireTime
) {
}
