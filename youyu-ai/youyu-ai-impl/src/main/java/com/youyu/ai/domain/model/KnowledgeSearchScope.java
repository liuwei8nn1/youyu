package com.youyu.ai.domain.model;

import java.util.List;
import java.util.Objects;

/**
 * 知识库检索范围。
 * <p>
 * 三种过滤条件可以组合：{@code docId} 限定单篇资料；{@code kbId} 限定单个知识库；
 * {@code allowedKbIds} 非 null 时表示权限范围（空列表代表没有任何可检索知识库，检索直接返回空，不调用 embedding）。
 * 管理端调试/评测显式指定范围时 {@code allowedKbIds} 传 null（不受普通用户权限限制）。
 */
public record KnowledgeSearchScope(Long docId, Long kbId, List<Long> allowedKbIds) {

    public KnowledgeSearchScope {
        if (allowedKbIds != null) {
            allowedKbIds = List.copyOf(allowedKbIds);
        }
    }

    public static KnowledgeSearchScope all() {
        return new KnowledgeSearchScope(null, null, null);
    }

    public static KnowledgeSearchScope ofDoc(Long docId) {
        return new KnowledgeSearchScope(Objects.requireNonNull(docId, "docId"), null, null);
    }

    public static KnowledgeSearchScope ofKb(Long kbId) {
        return new KnowledgeSearchScope(null, Objects.requireNonNull(kbId, "kbId"), null);
    }

    public static KnowledgeSearchScope ofKbIds(List<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return all();
        }
        return new KnowledgeSearchScope(null, null, List.copyOf(kbIds));
    }

    public static KnowledgeSearchScope ofAccessible(List<Long> accessibleKbIds) {
        return new KnowledgeSearchScope(null, null, accessibleKbIds == null ? List.of() : accessibleKbIds);
    }

    public static KnowledgeSearchScope ofDebug(Long docId, Long kbId) {
        return new KnowledgeSearchScope(docId, kbId, null);
    }

    /** 没有任何可检索知识库：避免无意义的 embedding 调用，直接返回空结果。 */
    public boolean noAccess() {
        return allowedKbIds != null && allowedKbIds.isEmpty();
    }
}
