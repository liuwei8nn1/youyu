package com.youyu.user.domain.repository;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.user.domain.model.Merchant;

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
     * 分页查询商户（SQL 分页，随查询一起 count）
     *
     * @param page    分页参数
     * @param keyword 商户名称模糊匹配，可为空
     * @param status  状态过滤，可为空
     */
    Page<Merchant> listPage(Page<?> page, String keyword, Integer status);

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
