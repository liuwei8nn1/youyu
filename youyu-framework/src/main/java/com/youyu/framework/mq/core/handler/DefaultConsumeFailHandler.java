package com.youyu.framework.mq.core.handler;

import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 默认消费失败处理器
 * <p>
 * 行为：仅打 WARN 日志 + 手动 ACK。
 * 业务可以通过自定义 @Component 覆盖此实现（Spring 自动注入时优先取唯一 Bean）。
 * 如需多个实现并存，可加 @Primary 标注你的自定义实现。
 */
@Component
public class DefaultConsumeFailHandler implements ConsumeFailHandler {

    private static final Logger log = LoggerFactory.getLogger(DefaultConsumeFailHandler.class);

    @Override
    public void handle(YouYuMqMessage message, Exception exception, int retryCount, MqMessageContext ctx) {
        log.warn("MQ消费失败（默认处理器），topic={}, messageId={}, retryCount={}, payload={}",
                message.topic(), message.messageId(), retryCount,
                extractPayload(message), exception);
        // 安全兜底：手动 ACK，避免消息无限卡在 Pending 状态
        ctx.ack();
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) return truncate(sp.payload(), 200);
        if (message instanceof YouYuMqMessage.BytesPayload bp) return truncate(new String(bp.payload()), 200);
        return "";
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
