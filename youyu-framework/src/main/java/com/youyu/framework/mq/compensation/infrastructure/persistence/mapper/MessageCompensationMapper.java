package com.youyu.framework.mq.compensation.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.mq.compensation.infrastructure.persistence.entity.MessageCompensationDO;

/**
 * MQ 消息补偿表 Mapper
 * <p>
 * 由 starter 的 {@code MqCompensationAutoConfiguration} 通过 MapperFactoryBean 注册
 * （不在业务服务的 {@code @MapperScan} 扫描范围内）。
 */
public interface MessageCompensationMapper extends BaseDao<MessageCompensationDO> {
}
