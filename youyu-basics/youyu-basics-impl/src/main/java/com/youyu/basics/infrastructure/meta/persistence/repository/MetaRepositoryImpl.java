package com.youyu.basics.infrastructure.meta.persistence.repository;

import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.domain.meta.query.MetaPageQuery;
import com.youyu.basics.domain.meta.repository.MetaRepository;
import com.youyu.basics.infrastructure.meta.persistence.converter.MetaDOConverter;
import com.youyu.basics.infrastructure.meta.persistence.entity.MetaDO;
import com.youyu.basics.infrastructure.meta.persistence.mapper.MetaMapper;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.MerchantScopeIgnore;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * meta 配置仓储实现。
 * <p>
 * 管理端读写的商户条件由租户插件追加（{@code MetaDO} 实现 {@link MerchantScoped}）；
 * 内部读取 {@link #findByDomainAndMerchantAndTypeIgnoreScope} 与平台默认层的更新
 * {@link #updateDefault} 显式关掉租户条件：前者在服务间调用里没有登录上下文、商户号由调用方给出，
 * 后者写的是 {@code merchant_id = -1} 的默认行（不属于任何商户边界），
 * 都属于受控的「单条语句无边界」用法。
 * <p>
 * 所有查询都额外追加 {@code domain = 当前模块}：{@code yy_meta} 是多服务共用的表，
 * {@code domain} 用来隔离各领域的数据，避免相互覆盖。
 */
@Repository
public class MetaRepositoryImpl extends BaseRepositoryImpl<MetaDO, MetaMapper, Long>
        implements MetaRepository {

    @Override
    public MetaConfig findByDomainAndMerchantAndTypeIgnoreScope(String domain, Long merchantId, Integer metaType) {
        MetaDO metaDO = MerchantScopeIgnore.call(() -> baseDao.selectOne(new SmartQueryWrapper<MetaDO>()
                .eq(MetaDO.DOMAIN, domain)
                .eq(MerchantScoped.MERCHANT_ID, merchantId)
                .eq(MetaDO.META_TYPE, metaType)));
        return MetaDOConverter.toModel(metaDO);
    }

    @Override
    public Page<MetaConfig> page(Page<?> page, MetaPageQuery query) {
        SmartQueryWrapper<MetaDO> wrapper = new SmartQueryWrapper<MetaDO>()
                .eq(MetaDO.DOMAIN, query.domain())
                .eq(MetaDO.META_TYPE, query.metaType())
                .like(MetaDO.NAME, query.name())
                .eq(MetaDO.STATUS, query.status())
                .orderByDesc(MetaDO.UPDATE_TIME)
                .orderByDesc(MetaDO.ID);
        return selectPage(page, wrapper).transform(MetaDOConverter::toModel);
    }

    @Override
    public MetaConfig findById(Long id) {
        return MetaDOConverter.toModel(get(id));
    }

    @Override
    public boolean existsType(String domain, Long merchantId, Integer metaType) {
        return exists(new SmartQueryWrapper<MetaDO>()
                .eq(MetaDO.DOMAIN, domain)
                .eq(MerchantScoped.MERCHANT_ID, merchantId)
                .eq(MetaDO.META_TYPE, metaType));
    }

    @Override
    public Long save(MetaConfig meta) {
        MetaDO metaDO = MetaDOConverter.toDO(meta);
        super.save(metaDO);
        return metaDO.getId();
    }

    @Override
    public boolean update(MetaConfig meta) {
        return super.update(MetaDOConverter.toDO(meta)) > 0;
    }

    @Override
    public boolean updateDefault(MetaConfig meta) {
        // 平台默认行（merchant_id = -1）不在任何商户边界内，必须单条语句豁免
        return MerchantScopeIgnore.call(() -> super.update(MetaDOConverter.toDO(meta))) > 0;
    }


    @Override
    public boolean deleteById(Long id) {
        return deleteLogicByIdWithEntity(id);
    }
}
