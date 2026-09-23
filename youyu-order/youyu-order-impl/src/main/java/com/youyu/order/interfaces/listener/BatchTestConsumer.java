package com.youyu.order.interfaces.listener;

import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 批量消费测试消费者（仅 dev 环境）。
 * <p>
 * 验证批量链路：batchSize=10 → 框架一次拉取多条整体回调 {@code handle(List<String>)}。
 * 生产环境不加载（{@code @Profile("dev")}）。
 */
@Slf4j
@Component
@MqConsumer(group = "batch-test-consumer-group", batchSize = 10)
@Profile("dev")
public class BatchTestConsumer {

    @MqHandler(topic = "batch-test-topic", tag = "batch")
    public void handle(List<String> batch) {
        log.info("[BATCH-TEST] 收到一批消息，size={}, first={}",
                batch.size(), batch.isEmpty() ? "null" : batch.get(0));
    }
}