package com.youyu.basics.domain.meta.repository;

import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.domain.meta.query.MetaPageQuery;
import com.youyu.framework.datasource.mybatis.Page;

/**
 * meta 配置仓储。
 * <p>
 * 管理端读写走商户边界（平台看全量，商户员工只能看本商户）；内部读取按调用方显式传入的
 * {@code merchantId} 精确查询，不走当前线程上下文。
 */
public interface MetaRepository {

    /**
     * 按服务 + 商户 + 类型查询（内部读取专用）。
     * <p>
     * <b>显式绕过当前线程的商户边界</b>：服务间调用没有登录上下文，商户号由调用方给定；
     * 这是受控的「按 id 取回再判归属」模式，管理端不得使用。
     */
    MetaConfig findByDomainAndMerchantAndTypeIgnoreScope(String domain, Long merchantId, Integer metaType);

    /** 管理端分页（自动附带当前商户边界） */
    Page<MetaConfig> page(Page<?> page, MetaPageQuery query);

    /** 按主键查询（自动附带当前商户边界） */
    MetaConfig findById(Long id);

    /** 判断指定服务 + 商户下是否已存在该类型（自动附带当前商户边界，平台员工需显式传 merchantId） */
    boolean existsType(String domain, Long merchantId, Integer metaType);

    /** 新增，返回自增主键 */
    Long save(MetaConfig meta);

    /** 按主键更新，返回是否命中 */
    boolean update(MetaConfig meta);

    /** 按主键逻辑删除，返回是否命中 */
    boolean deleteById(Long id);
}
