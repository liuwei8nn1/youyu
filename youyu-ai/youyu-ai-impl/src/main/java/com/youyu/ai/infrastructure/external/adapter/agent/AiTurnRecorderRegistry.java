package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.ai.domain.model.ChatStreamEvent;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * 进程内轮次采集器注册表：按 turnId 查找本轮 {@link AiTurnRecorder}，结束后由 Agent 适配层清理。
 */
@Component
class AiTurnRecorderRegistry {

    private final ConcurrentMap<Long, AiTurnRecorder> recorders = new ConcurrentHashMap<>();

    AiTurnRecorder register(Long turnId, Long conversationId, Long userId, Consumer<ChatStreamEvent> onEvent,
                            int sseResultMaxChars) {
        if (turnId == null) {
            return null;
        }
        AiTurnRecorder recorder = new AiTurnRecorder(turnId, conversationId, userId, onEvent, sseResultMaxChars);
        recorders.put(turnId, recorder);
        return recorder;
    }

    AiTurnRecorder find(Long turnId) {
        return turnId == null ? null : recorders.get(turnId);
    }

    void remove(Long turnId, AiTurnRecorder recorder) {
        if (turnId == null || recorder == null) {
            return;
        }
        recorders.remove(turnId, recorder);
    }
}