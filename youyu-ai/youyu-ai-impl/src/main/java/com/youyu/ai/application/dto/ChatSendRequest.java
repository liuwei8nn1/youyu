package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.io.Serial;

/**
 * 用户端发送消息请求。
 * <p>
 * 信任边界：Controller 的 {@code @Valid} 触发本校验。userId 不在此入参——一律取登录态，
 * 防止客户端伪造归属。{@code productId} 可选，商品上下文按消息生效。
 */
@Data
@CheckForm
public class ChatSendRequest implements Form {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 消息文本长度上限 */
    private static final int TEXT_MAX_LENGTH = 4000;

    /** 会话 ID，可空：空表示新会话，服务端随首条消息创建并把 id 从 SSE meta 事件推回 */
    private Long conversationId;

    /** 消息文本，必填，最多 4000 字 */
    private String text;

    /** 可选商品上下文：该条消息引用的商品 */
    private Long productId;

    /** 可选指定模型 ID（来自 bootstrap 模型列表）；为空走场景路由兜底（后续自动模型的占位口） */
    private Long modelId;

    @Override
    public void validate() {
        AssertParam.assertTrue(text != null && !text.isBlank(), AiI18nKey.AI_MESSAGE_TEXT_REQUIRED);
        AssertParam.assertTrue(text == null || text.length() <= TEXT_MAX_LENGTH,
                AiI18nKey.AI_MESSAGE_TEXT_TOO_LONG, TEXT_MAX_LENGTH);
    }
}
