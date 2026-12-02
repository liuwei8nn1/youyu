package com.youyu.basics.domain.message.repository;

import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.domain.message.model.MessageUnreadCount;
import com.youyu.basics.domain.message.query.MessagePageQuery;
import com.youyu.basics.domain.message.query.MessageVisibleQuery;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * 消息仓储接口（公告 + 站内信）。
 * <p>
 * <b>为什么不用 MerchantScopedRepositoryImpl</b>：消息可见性是
 * {@code sender_merchant_id IN (0, 当前商户)} 的 OR 语义，而非单商户等值；
 * 该条件由仓储层在自定义 SQL 里显式拼接，应用层不自行拼可见性条件。
 */
public interface MessageRepository {

    /** 新增（草稿） */
    void save(Message message);

    /** 更新（按 id 全字段更新），返回是否真的命中了行 */
    boolean update(Message message);

    /** 按主键查询（含正文，管理端 / 详情用，不做可见性过滤） */
    Message findById(Long id);

    /** 管理端分页（不做可见性过滤，平台运营看全部） */
    Page<Message> pageQuery(Page<?> page, MessagePageQuery query);

    /**
     * 用户端可见消息分页（不含正文），可见性、过滤、排序全部在 SQL 完成。
     */
    Page<Message> pageVisible(Page<?> page, MessageVisibleQuery query);

    /**
     * 按 ID 取当前用户可见消息（含正文），不可见返回 null。
     */
    Message findVisibleById(Long id, MessageVisibleQuery query);

    /** 当前用户未读数（公告 / 站内信） */
    MessageUnreadCount countUnread(MessageVisibleQuery query);

    /** 当前用户全部可见未读消息标记为已读，返回本次新增的已读行数 */
    int markAllRead(MessageVisibleQuery query);

    /** 幂等键是否已存在 */
    boolean existsByIdempotentKey(String idempotentKey);

    /** 物理删除（仅草稿），返回是否真的命中了行 */
    boolean removeById(Long id);
}
