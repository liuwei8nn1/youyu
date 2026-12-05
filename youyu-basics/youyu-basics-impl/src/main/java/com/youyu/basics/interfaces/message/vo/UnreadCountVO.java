package com.youyu.basics.interfaces.message.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户未读消息计数 VO（顶栏铃铛）。
 */
@Data
@Schema(description = "用户未读消息计数 VO（顶栏铃铛）")
public class UnreadCountVO {

    /** 未读总数 */
    @Schema(description = "总数")
    private Integer total;

    /** 公告未读 */
    @Schema(description = "公告未读")
    private Integer notice;

    /** 站内信未读 */
    @Schema(description = "站内信未读")
    private Integer message;
}
