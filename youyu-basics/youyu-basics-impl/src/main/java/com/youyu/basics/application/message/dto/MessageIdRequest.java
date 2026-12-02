package com.youyu.basics.application.message.dto;

import lombok.Data;

/**
 * 仅带消息ID的入参（发布 / 撤回 / 删除 / 详情共用）。
 */
@Data
public class MessageIdRequest {

    /** 消息ID */
    private Long id;
}
