package com.youyu.framework.mq.enhancer.dlq.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.mq.enhancer.dlq.persistence.entity.DeadLetterDO;

/**
 * MQ 死信队列表 Mapper
 * <p>
 * 由 starter 的 {@code DlqAutoConfiguration} 通过 MapperFactoryBean 注册
 * （不在业务服务的 {@code @MapperScan} 扫描范围内）。
 */
public interface DeadLetterMapper extends BaseDao<DeadLetterDO> {
}
