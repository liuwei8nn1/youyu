package com.youyu.framework.mq.metrics;

import com.youyu.framework.mq.enhancer.dlq.DeadLetterRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MqBacklogMetricsTest {
    @Test
    @SuppressWarnings("unchecked")
    void pendingExcludesProcessedAndRefreshFailureKeepsLastSample() {
        var repo = mock(DeadLetterRepository.class);
        ObjectProvider<DeadLetterRepository> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(repo);
        when(repo.countByStatus("orders")).thenReturn(Map.of(0, 2L, 1, 5L)).thenThrow(new IllegalStateException());
        var metrics = new MqBacklogMetrics(mock(ObjectProvider.class), provider, "orders");
        var registry = new SimpleMeterRegistry();
        try {
            metrics.bindTo(registry);
            metrics.refresh();
            metrics.refresh();
            assertEquals(7, registry.get("yy.mq.dead.letter.total").gauge().value());
            assertEquals(2, registry.get("yy.mq.dead.letter.pending").gauge().value());
            assertEquals(1, registry.get("yy.mq.metrics.refresh.fail").tag("source", "dead_letter").counter().count());
        } finally {
            metrics.close();
            registry.close();
        }
    }
}
