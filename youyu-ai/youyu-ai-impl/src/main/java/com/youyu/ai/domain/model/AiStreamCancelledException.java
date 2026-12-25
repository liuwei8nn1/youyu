package com.youyu.ai.domain.model;

/**
 * 客户端主动停止生成（关闭 SSE 连接）导致流式调用被取消。
 * <p>
 * 与 {@link AiStreamAbortedException} 不同：取消时可能还没有输出任何内容；
 * 若已经产生回答/思考，适配器会按断流走 PARTIAL 分支，本异常只用于取消发生在首段输出前的情况。
 */
public final class AiStreamCancelledException extends RuntimeException {

    public AiStreamCancelledException() {
        super("客户端已停止生成");
    }
}
