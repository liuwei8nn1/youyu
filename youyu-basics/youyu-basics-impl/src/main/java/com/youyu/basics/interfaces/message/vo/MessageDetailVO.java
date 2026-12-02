package com.youyu.basics.interfaces.message.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 消息详情 VO（比列表 VO 多正文）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class MessageDetailVO extends MessageVO {

    /** 正文（纯文本） */
    private String content;
}
