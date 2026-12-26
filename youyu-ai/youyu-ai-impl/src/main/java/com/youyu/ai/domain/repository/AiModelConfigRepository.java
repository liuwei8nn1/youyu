package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiModelConfig;

import java.util.List;
import java.util.Optional;

/**
 * AI 模型配置仓储（领域层端口）。
 */
public interface AiModelConfigRepository {

    /**
     * 全量查询（管理端列表，含停用项）。
     */
    List<AiModelConfig> findAllModels();

    /**
     * 查询启用模型（供目录加载）。
     */
    List<AiModelConfig> findEnabledModels();

    /**
     * 按主键查询（逻辑删除的行查不到）。
     */
    Optional<AiModelConfig> findById(Long id);

    /**
     * 按主键查询并加行锁（SELECT ... FOR UPDATE，事务内使用；逻辑删除的行查不到）。
     */
    Optional<AiModelConfig> findByIdForUpdate(Long id);

    /**
     * {@code providerId + modelCode} 是否已配置（排除逻辑删除）。
     */
    boolean existsByProviderIdAndModel(Long providerId, String modelCode);

    /**
     * 某个提供商下的模型配置（删除提供商前做占用检查）。
     */
    List<AiModelConfig> findByProviderId(Long providerId);

    /**
     * 新建，返回主键。
     */
    Long save(AiModelConfig config);

    /**
     * 更新（按主键）。
     */
    void update(AiModelConfig config);

    /**
     * 逻辑删除。
     */
    void removeById(Long id);
}