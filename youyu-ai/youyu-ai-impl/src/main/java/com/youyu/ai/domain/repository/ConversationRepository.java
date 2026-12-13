package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.Conversation;

import java.util.List;
import java.util.Optional;

/**
 * 会话仓储（领域端口）。所有查询都按 userId 约束，杜绝跨用户访问。
 */
public interface ConversationRepository {

    /** 新增会话，返回数据库生成的主键 ID */
    Long save(Conversation conversation);

    /** 按 ID + 归属用户取会话；不属于该用户返回 empty */
    Optional<Conversation> findByIdAndUser(Long id, Long userId);

    /** 某用户的会话列表，按最后更新时间倒序 */
    List<Conversation> listByUser(Long userId, int limit);

    /** 逻辑删除会话（status 置 0），按 ID + 归属用户约束 */
    void softDelete(Long id, Long userId);

    /**
     * 递增轮数并刷新最后消息时间。
     * <p>
     * 递增在 SQL 里做（{@code turn_count = turn_count + 1}），不传绝对值：
     * 同一会话并发两条消息时，读-改-写会把轮数算少。
     */
    void touchAfterMessage(Long id, Long userId);

    /** 更新摘要（阶段 D 使用） */
    void updateSummary(Long id, Long userId, String summary);
}
