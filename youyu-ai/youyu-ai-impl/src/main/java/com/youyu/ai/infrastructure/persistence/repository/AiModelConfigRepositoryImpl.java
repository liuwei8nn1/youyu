package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiModelConfigRepository;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiModelConfigConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiModelConfigDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiModelConfigMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI 模型配置仓储实现。
 * <p>
 * 父子关系按 {@code provider_id} 关联；{@code providerCode} 是加载时回填的展示字段（不落库），
 * 统一在这里补齐，避免上层每个调用点各自回查提供商。
 */
@Repository
public class AiModelConfigRepositoryImpl
        extends BaseRepositoryImpl<AiModelConfigDO, AiModelConfigMapper, Long>
        implements AiModelConfigRepository {

    @Resource
    private AiProviderConfigRepository providerConfigRepository;

    @Override
    public List<AiModelConfig> findAllModels() {
        return enrich(selectList(null));
    }

    @Override
    public List<AiModelConfig> findEnabledModels() {
        return enrich(selectList(new SmartQueryWrapper<AiModelConfigDO>().eq(AiModelConfigDO.ENABLED, 1)));
    }

    @Override
    public Optional<AiModelConfig> findById(Long id) {
        AiModelConfigDO configDO = get(id);
        if (configDO == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(toModel(configDO));
    }

    @Override
    public Optional<AiModelConfig> findByIdForUpdate(Long id) {
        return Optional.ofNullable(getByIdForUpdate(id)).map(this::toModel);
    }

    @Override
    public boolean existsByProviderIdAndModel(Long providerId, String modelCode) {
        return exists(new SmartQueryWrapper<AiModelConfigDO>()
                .eq(AiModelConfigDO.PROVIDER_ID, providerId)
                .eq(AiModelConfigDO.MODEL_CODE, modelCode));
    }

    @Override
    public List<AiModelConfig> findByProviderId(Long providerId) {
        return enrich(selectList(new SmartQueryWrapper<AiModelConfigDO>()
                .eq(AiModelConfigDO.PROVIDER_ID, providerId)));
    }

    @Override
    public Long save(AiModelConfig config) {
        AiModelConfigDO configDO = AiModelConfigConverter.toDO(config);
        super.save(configDO);
        return configDO.getId();
    }

    @Override
    public void update(AiModelConfig config) {
        super.update(AiModelConfigConverter.toDO(config));
    }

    @Override
    public void removeById(Long id) {
        deleteById(id);
    }

    private AiModelConfig toModel(AiModelConfigDO configDO) {
        AiModelConfig config = AiModelConfigConverter.toModel(configDO);
        if (config != null && config.getProviderId() != null) {
            providerConfigRepository.findById(config.getProviderId())
                    .ifPresent(provider -> config.attachProviderCode(provider.getProviderCode()));
        }
        return config;
    }

    /** 批量回填提供商编码：一次查全部提供商，避免逐行 N+1 */
    private List<AiModelConfig> enrich(List<AiModelConfigDO> rows) {
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> codes = new HashMap<>();
        for (AiProviderConfig provider : providerConfigRepository.findAllProviders()) {
            codes.put(provider.getId(), provider.getProviderCode());
        }
        List<AiModelConfig> result = new ArrayList<>(rows.size());
        for (AiModelConfigDO row : rows) {
            AiModelConfig config = AiModelConfigConverter.toModel(row);
            if (config != null) {
                config.attachProviderCode(codes.get(config.getProviderId()));
                result.add(config);
            }
        }
        // 统一排序口径：展示排序升序 → 权重降序 → 提供商编码 → 模型编码 → 主键兜底
        result.sort(Comparator.comparingInt(AiModelConfig::getSortOrder)
                .thenComparing(Comparator.comparingInt(AiModelConfig::getWeight).reversed())
                .thenComparing(AiModelConfig::getProviderCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(AiModelConfig::getModelCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(AiModelConfig::getId, Comparator.nullsLast(Long::compareTo)));
        return result;
    }
}
