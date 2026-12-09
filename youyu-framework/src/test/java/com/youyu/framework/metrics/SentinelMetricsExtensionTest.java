package com.youyu.framework.metrics;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SentinelMetricsExtension 单元测试
 * <p>
 * 只验证拦截计数与类型归一化：不起 Spring，不初始化 Sentinel 上下文，直接用 SimpleMeterRegistry 断言数值。
 */
class SentinelMetricsExtensionTest {

    @Test
    void addBlockCountsByResourceAndType() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SentinelMetricsExtension extension = new SentinelMetricsExtension(registry);

        extension.addBlock("global_ip_limit", 1, "", new FlowException("test"));
        extension.addBlock("global_ip_limit", 2, "", new FlowException("test"));
        extension.addBlock("user_rate_limit", 1, "", new DegradeException("test"));

        assertEquals(3.0, registry.get("youyu.sentinel.block")
                .tag("resource", "global_ip_limit")
                .tag("type", "flow")
                .counter().count());
        assertEquals(1.0, registry.get("youyu.sentinel.block")
                .tag("resource", "user_rate_limit")
                .tag("type", "degrade")
                .counter().count());

        // 放行回调每个请求都会触发，必须不产生指标
        extension.addPass("global_ip_limit", 1);
        assertEquals(2, registry.getMeters().size());
    }
}
