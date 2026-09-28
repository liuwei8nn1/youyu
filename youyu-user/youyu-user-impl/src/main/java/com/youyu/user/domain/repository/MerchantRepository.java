package com.youyu.user.domain.repository;

import com.youyu.user.domain.model.Merchant;
import com.youyu.user.infrastructure.persistence.entity.MerchantDO;

import java.util.List;
import java.util.Optional;

/**
 * 商户仓储接口
 */
public interface MerchantRepository {

    /**
     * 保存商户
     *
     * @return 商户ID
     */
    Long save(Merchant merchant);

    /**
     * 更新商户
     */
    void update(Merchant merchant);

    /**
     * 根据ID查询
     */
    Optional<Merchant> findById(Long id);

    /**
     * 根据商户编码查询
     */
    Optional<Merchant> findByCode(String merchantCode);

    /**
     * 查询所有商户
     */
    List<Merchant> listAll();

    /**
     * 按商户ID集合查询
     */
    List<Merchant> findByIds(List<Long> ids);

    /**
     * 按名称模糊查询
     */
    List<Merchant> findByNameLike(String keyword);

    /**
     * 检查商户编码是否存在
     */
    boolean existsByCode(String merchantCode);

    /**
     * 删除商户（逻辑删除）
     *
     * @return true-确实删除了；false-不存在
     */
    boolean removeById(Long id);
}
