package com.youyu.basics.infrastructure.notification.persistence.mapper;

import com.youyu.basics.infrastructure.notification.persistence.entity.NotificationDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 通知 Mapper
 */
@Mapper
public interface NotificationMapper extends BaseDao<NotificationDO> {
}
