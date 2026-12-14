package com.youyu.ai.domain.model;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * 发消息过程中的流式事件（领域层 → 接口层的统一出口）。
 * <p>
 * 应用层只产出这几种事件，Controller 负责把它们转成 SSE 的 {@code event:} 帧；
 * 这样应用层不依赖 Spring WebFlux / SseEmitter，也便于单测断言事件序列。
 *
 * @param type           事件类型：meta / delta / sources / done / error
 * @param text           增量文本（delta 时有值）
 * @param sources        引用来源（sources 时有值；阶段 A 为空列表，阶段 B 由检索填充）
 * @param answer         完整回答（done 时有值）
 * @param message        错误信息（error 时有值）
 * @param conversationId 会话 ID（meta 时有值）：新会话由服务端在首条消息时创建，
 *                       客户端从这里拿真实 id 后续续聊，不再有独立的"新建会话"接口
 */
public record ChatStreamEvent(String type, @Nullable String text, @Nullable List<?> sources,
                              @Nullable String answer, @Nullable String message,
                              @Nullable Long conversationId) {

    public static final String TYPE_META = "meta";
    public static final String TYPE_DELTA = "delta";
    public static final String TYPE_SOURCES = "sources";
    public static final String TYPE_DONE = "done";
    public static final String TYPE_ERROR = "error";

    /** 会话身份事件：必须是第一个事件，先于任何 delta */
    public static ChatStreamEvent meta(long conversationId) {
        return new ChatStreamEvent(TYPE_META, null, null, null, null, conversationId);
    }

    public static ChatStreamEvent delta(String text) {
        return new ChatStreamEvent(TYPE_DELTA, text, null, null, null, null);
    }

    public static ChatStreamEvent sources(List<?> sources) {
        return new ChatStreamEvent(TYPE_SOURCES, null, sources, null, null, null);
    }

    public static ChatStreamEvent done(String answer) {
        return new ChatStreamEvent(TYPE_DONE, null, null, answer, null, null);
    }

    public static ChatStreamEvent error(String message) {
        return new ChatStreamEvent(TYPE_ERROR, null, null, null, message, null);
    }
}
