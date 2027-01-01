package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.ChatTurn;

import java.util.List;
import java.util.Optional;

/**
 * AI 会话轮次仓储端口。
 */
public interface AiTurnRepository {

    /** 同一轮失败后允许的最大重试次数 */
    int MAX_RETRIES_PER_TURN = 5;

    /**
     * 开流前插入 RUNNING 轮次，返回自增主键作为 turn_id。
     */
    Long insertRunning(Long conversationId, Long userId, String traceId);

    /** 轮次是否归属于该会话与用户、是该会话最后一轮，且处于可重试的失败状态（FAIL 且非 SAVE_FAILED） */
    boolean isRetryableFailedTurn(Long turnId, Long conversationId, Long userId);

    /**
     * 原子增加该轮重试次数并切到 RUNNING（同时清空旧错误码、写入本次重试的 traceId）；
     * 仅当轮次归属匹配、状态为 FAIL 且未超过上限时成功。
     */
    boolean tryIncrementRetry(Long turnId, Long conversationId, Long userId, String traceId);

    /** 按主键查轮次（重试复用原轮次时读取上下文快照中的商品 ID） */
    Optional<ChatTurn> findById(Long turnId);

    /** 按会话查全部轮次（按 id 升序） */
    List<ChatTurn> listByConversation(Long conversationId);

    /** 按会话只查轮次 id 与上下文快照（会话详情回填商品上下文，避免加载检索正文 / 候选大字段） */
    List<ChatTurn> listContextSnapshotsByConversation(Long conversationId);

    /**
     * 收尾：更新检索快照与最终状态（按主键 turn_id 更新）。
     */
    void updateResult(ChatTurn turn);

    /** 按会话 ID 物理删除全部轮次（删会话时级联） */
    void deleteByConversation(Long conversationId);
}