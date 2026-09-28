package com.youyu.user.infrastructure.persistence.mapper;

import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.user.infrastructure.persistence.entity.MerchantDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商户Mapper
 */
@Mapper
public interface MerchantMapper extends BaseDao<MerchantDO> {
}
