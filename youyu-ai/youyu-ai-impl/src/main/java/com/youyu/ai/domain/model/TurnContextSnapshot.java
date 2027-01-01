package com.youyu.ai.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.youyu.common.util.JacksonJsonUtil;

import java.util.List;

/**
 * 轮次注入上下文快照（落 {@code yy_ai_turn.context_snapshot} JSONB）。
 * <p>
 * 只记录「本轮注入过什么」：商品上下文 {@code productId}、本轮检索范围 {@code kbIds}；
 * 后续新增注入上下文（订单是否注入、工具事实摘要等）往这里加字段，不再给轮次表加列。
 * 业务上需要查询 / 关联为主的字段仍应保留独立列（如工具明细在 {@code yy_ai_tool_call}）。
 */
public record TurnContextSnapshot(Long productId, List<Long> kbIds) {

    /** 空快照：无商品上下文、未检索 */
    public static final TurnContextSnapshot EMPTY = new TurnContextSnapshot(null, List.of());

    public TurnContextSnapshot {
        kbIds = kbIds == null ? List.of() : List.copyOf(kbIds);
    }

    public static TurnContextSnapshot of(Long productId, List<Long> kbIds) {
        if (productId == null && (kbIds == null || kbIds.isEmpty())) {
            return EMPTY;
        }
        return new TurnContextSnapshot(productId, kbIds);
    }

    /** 是否没有任何注入上下文（无商品、未检索）；仅业务判断用，不参与 JSON 序列化 */
    @JsonIgnore
    public boolean isEmpty() {
        return productId == null && kbIds.isEmpty();
    }

    public String toJson() {
        return JacksonJsonUtil.toJson(this);
    }

    /** 解析快照 JSON；空串或解析失败按空快照处理（历史数据 / 异常快照不阻断业务） */
    public static TurnContextSnapshot parse(String json) {
        if (json == null || json.isBlank()) {
            return EMPTY;
        }
        try {
            TurnContextSnapshot snapshot = JacksonJsonUtil.fromJson(json, TurnContextSnapshot.class);
            return snapshot == null ? EMPTY : snapshot;
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
