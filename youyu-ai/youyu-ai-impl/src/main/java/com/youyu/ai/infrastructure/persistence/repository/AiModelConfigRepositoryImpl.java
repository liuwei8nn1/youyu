package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.repository.AiModelConfigRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiModelConfigConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiModelConfigDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiModelConfigMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * AI 模型配置仓储实现。
 */
@Repository
public class AiModelConfigRepositoryImpl
        extends BaseRepositoryImpl<AiModelConfigDO, AiModelConfigMapper, Long>
        implements AiModelConfigRepository {

    @Override
    public List<AiModelConfig> findAllModels() {
        return CollectionUtil.toList(selectList(null), AiModelConfigConverter::toModel);
    }

    @Override
    public List<AiModelConfig> findEnabledModels() {
        return CollectionUtil.toList(
                selectList(new SmartQueryWrapper<AiModelConfigDO>().eq(AiModelConfigDO.ENABLED, 1)),
                AiModelConfigConverter::toModel);
    }

    @Override
    public Optional<AiModelConfig> findById(Long id) {
        return Optional.ofNullable(AiModelConfigConverter.toModel(get(id)));
    }

    @Override
    public boolean existsByProviderAndModel(String providerCode, String modelCode) {
        return exists(new SmartQueryWrapper<AiModelConfigDO>()
                .eq(AiModelConfigDO.PROVIDER_CODE, providerCode)
                .eq(AiModelConfigDO.MODEL_CODE, modelCode));
    }

    @Override
    public List<AiModelConfig> findByProviderCode(String providerCode) {
        return CollectionUtil.toList(
                selectList(new SmartQueryWrapper<AiModelConfigDO>()
                        .eq(AiModelConfigDO.PROVIDER_CODE, providerCode)),
                AiModelConfigConverter::toModel);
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
}