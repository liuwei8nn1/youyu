package com.youyu.auth.domain.repository;

import java.util.List;

/**
 * 商户可用菜单仓储接口（平台配置的功能上限）
 */
public interface MerchantMenuRepository {

    /**
     * 查某商户可用的菜单ID列表
     */
    List<Long> findMenuIdsByMerchantId(Long merchantId);

    /**
     * 统计某商户已配置的菜单数量
     */
    int countByMerchantId(Long merchantId);

    /**
     * 清空某商户的可用菜单（全量替换前调用）
     */
    void deleteByMerchantId(Long merchantId);

    /**
     * 删除某个菜单在所有商户上的可用记录（菜单被删除时清理）
     * <p>
     * 上限表没有级联外键，菜单删了这里不清就会留下指向不存在菜单的行；
     * 查询侧按现存菜单过滤所以看不见，但会一直攒着。
     *
     * @param menuId 菜单ID
     * @return 删除的行数
     */
    int deleteByMenuId(Long menuId);

    /**
     * 批量写入某商户的可用菜单
     */
    void batchInsert(Long merchantId, List<Long> menuIds);
}
