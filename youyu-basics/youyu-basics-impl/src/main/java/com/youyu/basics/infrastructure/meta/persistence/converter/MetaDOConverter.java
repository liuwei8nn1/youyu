package com.youyu.basics.infrastructure.meta.persistence.converter;

import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.infrastructure.meta.persistence.entity.MetaDO;
import org.jspecify.annotations.Nullable;

/**
 * 通用配置 DO ↔ 领域模型转换。
 */
public final class MetaDOConverter {

    private MetaDOConverter() {
    }

    @Nullable
    public static MetaConfig toModel(@Nullable MetaDO metaDO) {
        if (metaDO == null) {
            return null;
        }
        return new MetaConfig(
                metaDO.getId(),
                metaDO.getMerchantId(),
                metaDO.getDomain(),
                metaDO.getMetaType(),
                metaDO.getName(),
                metaDO.getMetaValue(),
                metaDO.getStatus(),
                metaDO.getUpdateTime());
    }

    public static MetaDO toDO(MetaConfig meta) {
        MetaDO metaDO = new MetaDO();
        metaDO.setId(meta.id());
        metaDO.setMerchantId(meta.merchantId());
        metaDO.setDomain(meta.domain());
        metaDO.setMetaType(meta.metaType());
        metaDO.setName(meta.name());
        metaDO.setMetaValue(meta.value());
        metaDO.setStatus(meta.status());
        return metaDO;
    }
}
