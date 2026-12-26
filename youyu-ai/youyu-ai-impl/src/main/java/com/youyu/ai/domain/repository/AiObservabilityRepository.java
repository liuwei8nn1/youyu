package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiUsageStat;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.query.AiCallRecordQuery;
import com.youyu.ai.domain.query.AiConversationQuery;
import com.youyu.ai.domain.query.AiUsageStatsQuery;
import com.youyu.framework.datasource.mybatis.Page;

import java.util.List;
import java.util.Optional;

/**
 * AI 运行观测只读查询仓储（管理端调用账本 / 用量统计 / 会话追踪）。
 * <p>
 * 只提供读操作，不暴露任何修改入口；跨表详情由应用服务用现有仓储装配。
 */
public interface AiObservabilityRepository {

    /** 调用账本分页（按创建时间、id 倒序） */
    Page<AiCallRecord> pageCallRecords(Page<?> page, AiCallRecordQuery query);

    /** 按主键取调用记录（含请求/响应正文，正文是否为空由落库时开关决定） */
    Optional<AiCallRecord> findCallRecord(Long id);

    /** 某会话的全部调用记录（按 turn_id、id 升序） */
    List<AiCallRecord> listCallRecordsByConversation(Long conversationId);

    /** 用量日统计分页（按日期、成本倒序） */
    Page<AiUsageStat> pageUsageStats(Page<?> page, AiUsageStatsQuery query);

    /** 会话分页（含已删除会话，按更新时间倒序） */
    Page<Conversation> pageConversations(Page<?> page, AiConversationQuery query);

    /** 按主键取会话（含已删除会话） */
    Optional<Conversation> findConversation(Long id);

    /** 某会话的全部轮次（按 turn_id 升序） */
    List<ChatTurn> listTurnsByConversation(Long conversationId);
}