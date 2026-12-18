package com.youyu.basics.infrastructure.message.persistence.mapper;

import com.youyu.basics.infrastructure.message.persistence.entity.MessageUserStateDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 消息用户状态 Mapper。
 */
@Mapper
public interface MessageUserStateMapper extends BaseDao<MessageUserStateDO> {

    /**
     * 标记单条已读（幂等：唯一键 message_id + identity_id 冲突时忽略）。
     */
    @Insert("""
            INSERT INTO yy_message_user_state (message_id, identity_id, user_type, read_time)
            VALUES (#{messageId}, #{identityId}, #{userType}, CURRENT_TIMESTAMP)
            ON CONFLICT (message_id, identity_id) DO NOTHING
            """)
    int markRead(@Param("messageId") Long messageId,
                 @Param("identityId") Long identityId,
                 @Param("userType") Integer userType);
}