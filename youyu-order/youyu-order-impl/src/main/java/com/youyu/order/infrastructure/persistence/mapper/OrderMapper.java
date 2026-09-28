package com.youyu.order.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.order.infrastructure.persistence.entity.OrderDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单 Mapper
 * <p>
 * 库存扣减 / 回滚属于 product 域，由 {@code ProductMapper} 承担，
 * 订单服务通过 MQ 通知 product-service 执行，不在这里跨服务改别人的表。
 */
@Mapper
public interface OrderMapper extends BaseDao<OrderDO> {
}
