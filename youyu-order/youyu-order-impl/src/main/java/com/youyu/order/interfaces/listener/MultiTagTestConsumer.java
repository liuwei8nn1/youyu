package com.youyu.order.interfaces.listener;

import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 多方法消费者测试（仅 dev 环境）。
 * <p>
 * 验证注解重构后的核心新能力：一个 @MqConsumer 类可以写多个 @MqHandler 方法，
 * 每个方法订阅不同的 tag，框架为每个方法独立注册一个订阅。
 */
@Slf4j
@Component
@MqConsumer(group = "multi-tag-test-group")
@Profile("dev")
public class MultiTagTestConsumer {

    @MqHandler(topic = "multi-tag-test-topic", tag = "tag-a")
    public void handleTagA(String message) {
        log.info("[MULTI-TAG] tag=A 收到消息: {}", message);
    }

    @MqHandler(topic = "multi-tag-test-topic", tag = "tag-b")
    public void handleTagB(String message) {
        log.info("[MULTI-TAG] tag=B 收到消息: {}", message);
    }
}