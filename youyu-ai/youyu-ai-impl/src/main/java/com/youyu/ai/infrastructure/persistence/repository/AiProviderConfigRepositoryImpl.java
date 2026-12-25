package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiProviderConfigConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiProviderConfigDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiProviderConfigMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * AI 提供商配置仓储实现。
 * <p>
 * 写方法只搬运领域模型，加解密由 {@code EncryptedFieldInterceptor} 在 DO 层完成：
 * 写 {@code apiKey}（明文、不落库）→ 框架写入 {@code api_key_cipher}；读反之。
 */
@Repository
public class AiProviderConfigRepositoryImpl
        extends BaseRepositoryImpl<AiProviderConfigDO, AiProviderConfigMapper, Long>
        implements AiProviderConfigRepository {

    @Override
    public List<AiProviderConfig> findEnabled() {
        return CollectionUtil.toList(
                selectList(new SmartQueryWrapper<AiProviderConfigDO>()
                        .eq(AiProviderConfigDO.ENABLED, 1)),
                AiProviderConfigConverter::toModel);
    }

    @Override
    public List<AiProviderConfig> findAllProviders() {
        List<AiProviderConfig> providers = new ArrayList<>(
                CollectionUtil.toList(selectList(null), AiProviderConfigConverter::toModel));
        // 管理端列表排序：展示排序升序 → 权重降序 → 提供商编码 → 主键兜底
        providers.sort(Comparator.comparingInt(AiProviderConfig::getSortOrder)
                .thenComparing(Comparator.comparingInt(AiProviderConfig::getWeight).reversed())
                .thenComparing(AiProviderConfig::getProviderCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(AiProviderConfig::getId, Comparator.nullsLast(Long::compareTo)));
        return providers;
    }

    @Override
    public Optional<AiProviderConfig> findById(Long id) {
        return Optional.ofNullable(AiProviderConfigConverter.toModel(get(id)));
    }

    @Override
    public boolean existsByCode(String providerCode) {
        return exists(AiProviderConfigDO.PROVIDER_CODE, providerCode);
    }

    @Override
    public Long save(AiProviderConfig config) {
        AiProviderConfigDO configDO = AiProviderConfigConverter.toDO(config);
        super.save(configDO);
        return configDO.getId();
    }

    @Override
    public void update(AiProviderConfig config) {
        super.update(AiProviderConfigConverter.toDO(config));
    }

    @Override
    public void removeById(Long id) {
        deleteById(id);
    }

    @Override
    public int clearDefault() {
        return update(updateWrapper().eq(AiProviderConfigDO.IS_DEFAULT, 1)
                .set(AiProviderConfigDO.IS_DEFAULT, 0));
    }

    @Override
    public void updateHealth(Long id, String healthStatus, LocalDateTime checkTime) {
        update(updateWrapper().eq(AiProviderConfigDO.ID, id)
                .set(AiProviderConfigDO.HEALTH_STATUS, healthStatus)
                .set(AiProviderConfigDO.LAST_CHECK_TIME, checkTime));
    }
}
