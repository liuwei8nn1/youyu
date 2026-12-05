package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 仅带消息ID的入参（发布 / 撤回 / 删除 / 详情共用）。
 */
@Data
@Schema(description = "仅带消息ID的入参（发布 / 撤回 / 删除 / 详情共用）")
public class MessageIdRequest {

    /** 消息ID */
    @Schema(description = "主键ID")
    private Long id;
}
