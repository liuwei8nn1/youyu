package com.youyu.auth.infrastructure.persistence.mapper;

import com.youyu.auth.infrastructure.persistence.entity.MerchantMenuDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * 商户可用菜单 Mapper
 */
@Mapper
public interface MerchantMenuMapper extends BaseDao<MerchantMenuDO> {
}
