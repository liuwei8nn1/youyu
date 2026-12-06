package com.youyu.seckill.domain.repository;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.seckill.domain.model.SeckillActivity;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 秒杀活动仓储接口（领域层）
 */
public interface SeckillActivityRepository {

    /**
     * 根据ID查询活动
     */
    SeckillActivity findById(Long id);

    /**
     * 根据商品ID查询活动（带商户边界，管理端用）
     */
    SeckillActivity findByProductId(Long productId);

    /**
     * 根据商品ID查询活动，<b>越过商户边界</b>
     * <p>
     * C 端下单回源用：顾客没有商户归属，按商品查「这货在秒杀吗」是跨商户的公开查询，
     * 走边界只会 fail closed。活动能不能卖由活动自身状态（{@code assertActive}）决定，
     * 不涉及数据归属判定。
     */
    SeckillActivity findByProductIdIgnoreScope(Long productId);

    /**
     * 分页查询活动（按活动ID倒序，商户边界由实现类控制）
     */
    Page<SeckillActivity> listPage(Page<?> page);

    /**
     * 查询进行中 / 即将开始的活动（C 端公开数据，越过商户边界）
     * <p>
     * 筛选条件：{@code end_time > now}，按开始时间正序，最多返回 {@code limit} 条。
     *
     * @param now   当前时间
     * @param limit 最大条数
     */
    List<SeckillActivity> listPublic(LocalDateTime now, int limit);

    /**
     * 保存活动
     */
    void save(SeckillActivity activity);

    /**
     * 更新活动
     */
    void update(SeckillActivity activity);

    /**
     * 删除活动
     */
    void delete(Long id);
}
