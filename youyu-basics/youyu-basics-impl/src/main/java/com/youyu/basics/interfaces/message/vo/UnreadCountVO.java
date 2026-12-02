package com.youyu.basics.interfaces.message.vo;

import lombok.Data;

/**
 * 用户未读消息计数 VO（顶栏铃铛）。
 */
@Data
public class UnreadCountVO {

    /** 未读总数 */
    private Integer total;

    /** 公告未读 */
    private Integer notice;

    /** 站内信未读 */
    private Integer message;
}
