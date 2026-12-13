package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiProviderConfig;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * AI 提供商仓储（领域层端口）。
 */
public interface AiProviderConfigRepository {

    /**
     * 查询所有启用的提供商（含未配 key 的，是否可用由调用方用 {@link AiProviderConfig#usable()} 判断）。
     */
    List<AiProviderConfig> findEnabled();

    /**
     * 全量查询（管理端列表，含停用与无 key 的）。
     */
    List<AiProviderConfig> findAllProviders();

    /**
     * 按主键查询（逻辑删除的行查不到）。
     */
    Optional<AiProviderConfig> findById(Long id);

    /**
     * 编码是否已被占用（排除逻辑删除）。
     */
    boolean existsByCode(String providerCode);

    /**
     * 新建，返回主键。
     */
    Long save(AiProviderConfig config);

    /**
     * 更新（按主键，全字段覆盖）。
     */
    void update(AiProviderConfig config);

    /**
     * 逻辑删除。
     */
    void removeById(Long id);

    /**
     * 清掉当前默认标记（设新默认前调用），返回受影响行数。
     */
    int clearDefault();

    /**
     * 只更新连通性结论，不碰 {@code config_version}。
     */
    void updateHealth(Long id, String healthStatus, LocalDateTime checkTime);
}
