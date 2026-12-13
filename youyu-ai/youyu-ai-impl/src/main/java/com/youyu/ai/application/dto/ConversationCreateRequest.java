package com.youyu.ai.application.dto;

import jakarta.annotation.Nullable;
import lombok.Data;

/**
 * 新建会话请求（用户端）。userId 不在此入参——一律取登录态。
 */
@Data
public class ConversationCreateRequest {

    /** 会话标题，可选；留空则用默认标题 */
    @Nullable
    private String title;
}
