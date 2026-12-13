package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.io.Serial;

/**
 * 用户端发送消息请求。
 * <p>
 * 信任边界：Controller 的 {@code @Valid} 触发本校验。userId 不在此入参——一律取登录态，
 * 防止客户端伪造归属。{@code productId} 可选，商品上下文按消息生效。
 */
@Data
@CheckForm(label = "AI 助理发送消息")
public class ChatSendRequest implements Form {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 消息文本长度上限 */
    private static final int TEXT_MAX_LENGTH = 4000;

    /** 会话 ID，必填 */
    private Long conversationId;

    /** 消息文本，必填，最多 4000 字 */
    private String text;

    /** 可选商品上下文：该条消息引用的商品 */
    private Long productId;

    @Override
    public void validate() {
        if (conversationId == null) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_CONVERSATION_ID_REQUIRED));
        }
        if (text == null || text.isBlank()) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_MESSAGE_TEXT_REQUIRED));
        }
        if (text.length() > TEXT_MAX_LENGTH) {
            throw new ValidateException(I18N.msg(AiI18nKey.AI_MESSAGE_TEXT_TOO_LONG,
                    new Object[] { String.valueOf(TEXT_MAX_LENGTH) }));
        }
    }
}
