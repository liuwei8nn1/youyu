package com.youyu.seckill.infrastructure.persistence.repository;

import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.MerchantScopeIgnore;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.infrastructure.persistence.converter.SeckillActivityConverter;
import com.youyu.seckill.infrastructure.persistence.entity.SeckillActivityDO;
import com.youyu.seckill.infrastructure.persistence.mapper.SeckillActivityMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 秒杀活动仓储实现（基础设施层）
 * <p>
 * 继承 {@link MerchantScoped}：活动归属商品所属商户，
 * 商户员工只能读写本商户的活动，平台员工可见全量。
 * <p>
 * 顾客（无商户归属）不经过基类：C 端下单回源走 {@link #findByProductIdIgnoreScope(Long)}
 * 这条显式无边界查询；MQ 消费线程访问受约束的数据则必须显式
 * {@code MerchantContextHolder.runWithoutTenantScope} / {@code runAsMerchant}。
 */
@Slf4j
@Repository
public class SeckillActivityRepositoryImpl
        extends BaseRepositoryImpl<SeckillActivityDO, SeckillActivityMapper, Long>
        implements SeckillActivityRepository {

    @Override
    public SeckillActivity findById(Long id) {
        return SeckillActivityConverter.INSTANCE.toDomain(super.get(id));
    }

    @Override
    public SeckillActivity findByProductId(Long productId) {
        SmartQueryWrapper<SeckillActivityDO> wrapper = new SmartQueryWrapper<SeckillActivityDO>()
                .eq(SeckillActivityDO.PRODUCT_ID, productId);
        return SeckillActivityConverter.INSTANCE.toDomain(selectOne(wrapper));
    }

    @Override
    public SeckillActivity findByProductIdIgnoreScope(Long productId) {
        // C 端顾客没有商户归属，这条查询本身就是跨商户的公开数据 → 显式关掉租户条件
        SmartQueryWrapper<SeckillActivityDO> wrapper = new SmartQueryWrapper<SeckillActivityDO>()
                .eq(SeckillActivityDO.PRODUCT_ID, productId);
        return MerchantScopeIgnore.call(
                () -> SeckillActivityConverter.INSTANCE.toDomain(baseDao.selectOne(wrapper)));
    }

    @Override
    public Page<SeckillActivity> listPage(Page<?> page) {
        SmartQueryWrapper<SeckillActivityDO> wrapper = new SmartQueryWrapper<SeckillActivityDO>()
                .orderByDesc(SeckillActivityDO.ID);
        return selectPage(page, wrapper).transform(SeckillActivityConverter.INSTANCE::toDomain);
    }

    @Override
    public List<SeckillActivity> listPublic(LocalDateTime now, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        SmartQueryWrapper<SeckillActivityDO> wrapper = new SmartQueryWrapper<SeckillActivityDO>()
                .gt(SeckillActivityDO.END_TIME, now)
                .orderByAsc(SeckillActivityDO.START_TIME)
                .last("LIMIT " + safeLimit);
        // C 端公开数据：顾客没有商户归属，显式关掉租户条件
        return MerchantScopeIgnore.call(() -> baseDao.selectList(wrapper)).stream()
                .map(SeckillActivityConverter.INSTANCE::toDomain)
                .toList();
    }

    @Override
    public void save(SeckillActivity activity) {
        SeckillActivityDO activityDO = SeckillActivityConverter.INSTANCE.toDO(activity);
        super.save(activityDO);
        activity.setId(activityDO.getId());
        log.info("秒杀活动保存成功，activityId: {}, merchantId: {}, productId: {}",
                activityDO.getId(), activityDO.getMerchantId(), activityDO.getProductId());
    }

    /**
     * 更新活动
     * <p>
     * 走 {@code updateChecked}：版本不匹配（别人先改了）时抛冲突，由前台提示刷新。
     * 不用「读出来再整行覆盖」的静默 0 行——补库存的增量依赖旧值，静默覆盖会让 Redis 余量算错。
     */
    @Override
    public void update(SeckillActivity activity) {
        SeckillActivityDO activityDO = SeckillActivityConverter.INSTANCE.toDO(activity);
        super.updateChecked(activityDO);
        log.info("秒杀活动更新成功，activityId: {}, version: {}", activityDO.getId(), activityDO.getVersion());
    }

    @Override
    public void delete(Long id) {
        super.deleteById(id);
        log.info("秒杀活动删除成功，activityId: {}", id);
    }
}
