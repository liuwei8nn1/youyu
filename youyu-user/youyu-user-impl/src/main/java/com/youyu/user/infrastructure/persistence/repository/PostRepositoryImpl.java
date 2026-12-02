package com.youyu.user.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.common.util.ObjUtil;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.MerchantScopedRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.framework.web.util.PageUtil;
import com.youyu.user.domain.model.Post;
import com.youyu.user.domain.query.PostQuery;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.infrastructure.persistence.converter.PostConverter;
import com.youyu.user.infrastructure.persistence.entity.PostDO;
import com.youyu.user.infrastructure.persistence.mapper.PostMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

/**
 * 岗位仓储实现
 * <p>
 * 继承 {@link MerchantScopedRepositoryImpl}，商户边界由基类保证。
 * {@link #existsByCode(String)} 必须走带 {@code merchant_id} 的 wrapper，
 * 否则会变成全局唯一，商户 A 建过的编码商户 B 就再也用不了。
 */
@Slf4j
@Repository
public class PostRepositoryImpl extends MerchantScopedRepositoryImpl<PostDO, PostMapper, Long>
        implements PostRepository {

    @Override
    public Long save(Post post) {
        PostDO postDO = PostConverter.INSTANCE.toDO(post);
        super.save(postDO);
        log.info("岗位保存成功，postId: {}, merchantId: {}", postDO.getId(), postDO.getMerchantId());
        return postDO.getId();
    }

    @Override
    public void update(Post post) {
        PostDO postDO = PostConverter.INSTANCE.toDO(post);
        super.update(postDO);
        log.info("岗位更新成功，postId: {}", post.getId());
    }

    @Override
    public Optional<Post> findById(Long id) {
        return Optional.ofNullable(PostConverter.INSTANCE.toDomain(super.get(id)));
    }

    @Override
    public List<Post> listAll() {
        SmartQueryWrapper<PostDO> wrapper = new SmartQueryWrapper<PostDO>()
                .orderByAsc(PostDO.SORT_ORDER);
        return selectList(wrapper).stream()
                .map(PostConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public Page<Post> listPage(Page<?> page, PostQuery query) {
        SmartQueryWrapper<PostDO> wrapper = new SmartQueryWrapper<PostDO>();
        if (Boolean.TRUE.equals(query.platformOnly())) {
            wrapper.eq(MerchantScoped.MERCHANT_ID, MerchantScoped.PLATFORM_MERCHANT_ID);
        } else if (query.merchantId() != null) {
            wrapper.eq(MerchantScoped.MERCHANT_ID, query.merchantId());
        }
        if (StringUtils.hasText(query.keyword())) {
            wrapper.and(w -> w
                    .like(PostDO.POST_CODE, query.keyword())
                    .or().like(PostDO.POST_NAME, query.keyword()));
        }
        if (query.status() != null) {
            wrapper.eq(PostDO.STATUS, query.status());
        }
        wrapper.orderByAsc(PostDO.SORT_ORDER);

        Page<PostDO> doPage = baseDao.selectPage(ObjUtil.castType(page), scope(wrapper));
        return PageUtil.convert(doPage, PostConverter.INSTANCE::toDomain);
    }

    @Override
    public boolean existsByCode(String postCode) {
        SmartQueryWrapper<PostDO> wrapper = new SmartQueryWrapper<PostDO>()
                .eq(PostDO.POST_CODE, postCode);
        return count(wrapper) > 0;
    }

    @Override
    public void removeById(Long id) {
        boolean removed = super.deleteById(id);
        log.info("岗位删除{}，postId: {}", removed ? "成功" : "未命中（可能不属于当前商户）", id);
    }
}
