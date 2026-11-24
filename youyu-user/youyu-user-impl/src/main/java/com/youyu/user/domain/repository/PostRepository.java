package com.youyu.user.domain.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.user.domain.model.Post;
import com.youyu.user.infrastructure.persistence.entity.PostDO;

import java.util.List;
import java.util.Optional;

/**
 * 岗位仓储接口
 * <p>
 * 所有读写都由 {@code MerchantScopedRepositoryImpl} 追加 {@code merchant_id} 条件：
 * 商户只能看到本商户岗位，平台员工看到全平台。
 */
public interface PostRepository {

    /**
     * 保存岗位
     */
    Long save(Post post);

    /**
     * 更新岗位
     */
    void update(Post post);

    /**
     * 根据ID查询（带商户边界）
     */
    Optional<Post> findById(Long id);

    /**
     * 全部启用/禁用岗位
     */
    List<Post> listAll();

    /**
     * 分页查询
     *
     * @param merchantId   按商户筛选；null 表示不限制（仅平台员工有效）
     * @param platformOnly 只看平台岗位（merchant_id IS NULL，仅平台员工有效）
     */
    Page<Post> listPage(Page<PostDO> page, String keyword, Integer status,
                        Long merchantId, Boolean platformOnly);

    /**
     * 检查岗位编码是否已存在（同一商户内唯一）
     */
    boolean existsByCode(String postCode);

    /**
     * 删除岗位
     */
    void removeById(Long id);
}
