package com.youyu.auth.infrastructure.persistence.repository;

import com.youyu.auth.domain.repository.MerchantMenuRepository;
import com.youyu.auth.infrastructure.persistence.entity.MerchantMenuDO;
import com.youyu.auth.infrastructure.persistence.mapper.MerchantMenuMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 商户可用菜单仓储实现
 */
@Slf4j
@Repository
public class MerchantMenuRepositoryImpl extends BaseRepositoryImpl<MerchantMenuDO, MerchantMenuMapper, Long>
        implements MerchantMenuRepository {

    @Override
    public List<Long> findMenuIdsByMerchantId(Long merchantId) {
        SmartQueryWrapper<MerchantMenuDO> wrapper = new SmartQueryWrapper<MerchantMenuDO>()
                .eq(MerchantMenuDO.MERCHANT_ID, merchantId);
        return CollectionUtil.toList(baseDao.selectList(wrapper), MerchantMenuDO::getMenuId);
    }

    @Override
    public int countByMerchantId(Long merchantId) {
        SmartQueryWrapper<MerchantMenuDO> wrapper = new SmartQueryWrapper<MerchantMenuDO>()
                .eq(MerchantMenuDO.MERCHANT_ID, merchantId);
        return baseDao.selectCount(wrapper).intValue();
    }

    @Override
    @Transactional
    public void deleteByMerchantId(Long merchantId) {
        SmartQueryWrapper<MerchantMenuDO> wrapper = new SmartQueryWrapper<MerchantMenuDO>()
                .eq(MerchantMenuDO.MERCHANT_ID, merchantId);
        baseDao.delete(wrapper);
        log.info("清空商户可用菜单，merchantId: {}", merchantId);
    }

    @Override
    @Transactional
    public int deleteByMenuId(Long menuId) {
        SmartQueryWrapper<MerchantMenuDO> wrapper = new SmartQueryWrapper<MerchantMenuDO>()
                .eq(MerchantMenuDO.MENU_ID, menuId);
        int deleted = baseDao.delete(wrapper);
        log.info("删除菜单的商户可用记录，menuId: {}, 行数: {}", menuId, deleted);
        return deleted;
    }

    @Override
    @Transactional
    public void batchInsert(Long merchantId, List<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<MerchantMenuDO> rows = new ArrayList<>(menuIds.size());
        for (Long menuId : menuIds) {
            MerchantMenuDO row = new MerchantMenuDO();
            row.setMerchantId(merchantId);
            row.setMenuId(menuId);
            row.initTime(now);
            rows.add(row);
        }
        rows.forEach(baseDao::insert);
        log.info("批量写入商户可用菜单，merchantId: {}, count: {}", merchantId, menuIds.size());
    }
}
