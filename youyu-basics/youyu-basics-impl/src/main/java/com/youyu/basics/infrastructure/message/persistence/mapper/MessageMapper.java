package com.youyu.basics.infrastructure.message.persistence.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageDO;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageUnreadCountDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 消息 Mapper。
 * <p>
 * 用户端所有查询共用 {@link MessageSql#VISIBLE}：分页由 MyBatis-Plus 分页插件生成 count，
 * 不再拉全量到内存里过滤；未读数和全部已读同样是一条 SQL。
 */
@Mapper
public interface MessageMapper extends BaseDao<MessageDO> {

    String PAGE_COLUMNS = """
            SELECT m.id, m.message_kind, m.category, m.source_type, m.title, m.target_user_type,
                   m.sender_merchant_id, m.sender_id, m.sender_name, m.audience_type, m.audience_value,
                   m.action_type, m.link_url, m.biz_type, m.biz_id, m.status, m.pinned,
                   m.publish_time, m.expire_time, m.create_time
            FROM yy_message m
            """;

    /**
     * 用户端可见消息分页（不含正文）。
     * <p>
     * {@code page} 由分页插件拦截并自动生成 count，total 即真实可见总数。
     */
    @Select("<script>" + PAGE_COLUMNS + " WHERE " + MessageSql.VISIBLE
            + " ORDER BY m.pinned DESC, m.publish_time DESC, m.id DESC</script>")
    IPage<MessageDO> selectVisiblePage(IPage<MessageDO> page,
                                       @Param("userType") Integer userType,
                                       @Param("merchantId") Long merchantId,
                                       @Param("sid") Long sid,
                                       @Param("roleIds") List<Long> roleIds,
                                       @Param("messageKind") Integer messageKind,
                                       @Param("category") Integer category);

    /**
     * 按 ID 取当前用户可见消息（含正文），不可见返回 null。
     */
    @Select("<script>SELECT m.id, m.message_kind, m.category, m.source_type, m.title, m.target_user_type, "
            + "       m.sender_merchant_id, m.sender_id, m.sender_name, m.audience_type, m.audience_value, "
            + "       m.action_type, m.link_url, m.biz_type, m.biz_id, m.status, m.pinned, "
            + "       m.publish_time, m.expire_time, m.create_time, m.content "
            + "FROM yy_message m WHERE " + MessageSql.VISIBLE + " AND m.id = #{id}</script>")
    MessageDO selectVisibleById(@Param("id") Long id,
                                @Param("userType") Integer userType,
                                @Param("merchantId") Long merchantId,
                                @Param("sid") Long sid,
                                @Param("roleIds") List<Long> roleIds,
                                @Param("messageKind") Integer messageKind,
                                @Param("category") Integer category);

    /**
     * 未读数：公告 / 站内信分别统计，已读记录在 {@code yy_message_user_state}。
     */
    @Select("<script>"
            + "SELECT SUM(CASE WHEN m.message_kind = 1 THEN 1 ELSE 0 END) AS notice_count, "
            + "       SUM(CASE WHEN m.message_kind = 2 THEN 1 ELSE 0 END) AS message_count "
            + "FROM yy_message m "
            + "WHERE " + MessageSql.VISIBLE
            + "  AND NOT EXISTS (SELECT 1 FROM yy_message_user_state s "
            + "                  WHERE s.message_id = m.id AND s.identity_id = #{sid})"
            + "</script>")
    MessageUnreadCountDO countUnread(@Param("userType") Integer userType,
                                     @Param("merchantId") Long merchantId,
                                     @Param("sid") Long sid,
                                     @Param("roleIds") List<Long> roleIds,
                                     @Param("messageKind") Integer messageKind,
                                     @Param("category") Integer category);

    /**
     * 全部已读：把当前用户所有可见且未读的消息一次性写入已读表。
     * <p>
     * {@code INSERT IGNORE} 依赖 {@code uk_message_identity(message_id, identity_id)} 去重，
     * 重复执行不会报错；不再先查 ID 再分批插入。
     */
    @Insert("<script>"
            + "INSERT IGNORE INTO yy_message_user_state (message_id, identity_id, user_type, read_time) "
            + "SELECT m.id, #{sid}, #{userType}, NOW() "
            + "FROM yy_message m "
            + "WHERE " + MessageSql.VISIBLE
            + "  AND NOT EXISTS (SELECT 1 FROM yy_message_user_state s "
            + "                  WHERE s.message_id = m.id AND s.identity_id = #{sid})"
            + "</script>")
    int markAllRead(@Param("userType") Integer userType,
                    @Param("merchantId") Long merchantId,
                    @Param("sid") Long sid,
                    @Param("roleIds") List<Long> roleIds,
                    @Param("messageKind") Integer messageKind,
                    @Param("category") Integer category);
}
