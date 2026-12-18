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

    /**
     * 用户端可见消息分页（不含正文）。
     * <p>
     * {@code page} 由分页插件拦截并自动生成 count，total 即真实可见总数。
     */
    @Select("<script>" + """
            SELECT t.id, t.message_kind, t.category, t.source_type, t.title, t.target_user_type,
                   t.sender_merchant_id, t.sender_id, t.sender_name, t.audience_type, t.audience_value,
                   t.action_type, t.link_url, t.biz_type, t.biz_id, t.status, t.pinned,
                   t.publish_time, t.expire_time, t.create_time
            FROM yy_message t
            WHERE
            """ + MessageSql.VISIBLE + """
            ORDER BY t.pinned DESC, t.publish_time DESC, t.id DESC
            </script>""")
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
    @Select("<script>" + """
            SELECT t.*
            FROM yy_message t
            WHERE
            """ + MessageSql.VISIBLE + """
              AND t.id = #{id}
            </script>""")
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
    @Select("<script>" + """
            SELECT SUM(CASE WHEN t.message_kind = 1 THEN 1 ELSE 0 END) AS notice_count,
                   SUM(CASE WHEN t.message_kind = 2 THEN 1 ELSE 0 END) AS message_count
            FROM yy_message t
            WHERE
            """ + MessageSql.VISIBLE + """
              AND NOT EXISTS (SELECT 1 FROM yy_message_user_state s
                              WHERE s.message_id = t.id AND s.identity_id = #{sid})
            </script>""")
    MessageUnreadCountDO countUnread(@Param("userType") Integer userType,
                                     @Param("merchantId") Long merchantId,
                                     @Param("sid") Long sid,
                                     @Param("roleIds") List<Long> roleIds,
                                     @Param("messageKind") Integer messageKind,
                                     @Param("category") Integer category);

    /**
     * 全部已读：把当前用户所有可见且未读的消息一次性写入已读表。
     * <p>
     * {@code ON CONFLICT (message_id, identity_id) DO NOTHING} 依赖 {@code uk_message_state_identity(message_id, identity_id)} 去重，
     * 重复执行不会报错；不再先查 ID 再分批插入。
     */
    @Insert("<script>" + """
            INSERT INTO yy_message_user_state (message_id, identity_id, user_type, read_time)
            SELECT t.id, #{sid}, #{userType}, CURRENT_TIMESTAMP
            FROM yy_message t
            WHERE
            """ + MessageSql.VISIBLE + """
              AND NOT EXISTS (SELECT 1 FROM yy_message_user_state s
                              WHERE s.message_id = t.id AND s.identity_id = #{sid})
            ON CONFLICT (message_id, identity_id) DO NOTHING
            </script>""")
    int markAllRead(@Param("userType") Integer userType,
                    @Param("merchantId") Long merchantId,
                    @Param("sid") Long sid,
                    @Param("roleIds") List<Long> roleIds,
                    @Param("messageKind") Integer messageKind,
                    @Param("category") Integer category);
}