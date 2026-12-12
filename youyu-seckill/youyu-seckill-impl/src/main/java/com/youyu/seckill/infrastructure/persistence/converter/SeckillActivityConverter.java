package com.youyu.seckill.infrastructure.persistence.converter;

import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.infrastructure.persistence.entity.SeckillActivityDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 秒杀活动转换器（基础设施层）
 * <p>
 * <b>DO → 领域对象必须手写</b>：{@link SeckillActivity} 只有 getter、字段私有且无 setter，
 * MapStruct 生成实现时会静默跳过写不进去的属性（历史版本就只映射了 {@code id}，
 * 于是从库里回源的活动 productId/stock/seckillPrice 全是 null）。统一走
 * {@link SeckillActivity#restore} 工厂方法，字段增删在编译期就能发现。
 * <p>
 * 领域对象 → DO 方向由 MapStruct 按 getter/setter 自动映射（DO 是可变对象）。
 */
@Mapper
public interface SeckillActivityConverter {

    SeckillActivityConverter INSTANCE = Mappers.getMapper(SeckillActivityConverter.class);

    /**
     * DO 转领域对象
     */
    default SeckillActivity toDomain(SeckillActivityDO source) {
        if (source == null) {
            return null;
        }
        return SeckillActivity.restore(
                source.getId(),
                source.getMerchantId(),
                source.getProductId(),
                source.getStartTime(),
                source.getEndTime(),
                source.getStock(),
                source.getLimitPerUser(),
                source.getSeckillPrice(),
                source.getCreateTime(),
                source.getUpdateTime(),
                source.getVersion()
        );
    }

    /**
     * 领域对象转 DO
     */
    SeckillActivityDO toDO(SeckillActivity activity);
}
