package com.youyu.basics.infrastructure.message.persistence.mapper;

import com.youyu.basics.infrastructure.message.persistence.entity.MessageAudienceDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 消息指定人员名单 Mapper。
 */
@Mapper
public interface MessageAudienceMapper extends BaseDao<MessageAudienceDO> {
}
