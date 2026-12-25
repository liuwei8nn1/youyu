package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.api.constant.AiVendor;
import com.youyu.ai.api.constant.vendor.VendorParams;
import com.youyu.ai.application.dto.AiModelSaveRequest;
import com.youyu.ai.application.dto.AiProviderCreateRequest;
import com.youyu.ai.application.dto.AiProviderUpdateRequest;
import com.youyu.ai.application.dto.AiSceneRouteSaveRequest;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiModelConfigRepository;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.ai.interfaces.converter.AiConfigConverter;
import com.youyu.ai.interfaces.vo.AiModelVO;
import com.youyu.ai.interfaces.vo.AiProviderVO;
import com.youyu.ai.interfaces.vo.AiSceneRouteVO;
import com.youyu.ai.interfaces.vo.VendorOptionVO;
import com.youyu.ai.interfaces.vo.VendorPresetModelVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.cache.redis.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * AI 配置管理应用服务（管理端读写）
 * <p>
 * 写路径统一是「落库 → 发缓存同步广播 → 记操作日志」：
 * <ul>
 *   <li>密钥只在写入时出现明文，落库由 {@code @EncryptedField} 加密，读接口只回掩码；</li>
 *   <li>任何影响客户端构建的变更都会让 {@code config_version} +1，
 *       {@link ProviderCatalog} / {@link SceneRouteCatalog} / {@link com.youyu.ai.domain.service.ModelCatalog} 收到 {@code ai:config} 广播后重载快照；</li>
 *   <li>缓存同步未启用时（本地关掉 Redis Stream 的场景）退化为提交后直接刷新本机注册表，
 *       保证「管理端改完立刻生效」这件事不依赖中间件可用性。</li>
 * </ul>
 */
@Slf4j
@Service
public class AiConfigApplicationService {

    private static final int DEFAULT_TIMEOUT_MS = 30_000;
    private static final int DEFAULT_MAX_RETRIES = 2;

    @Resource
    private AiProviderConfigRepository providerConfigRepository;

    @Resource
    private AiSceneRouteRepository sceneRouteRepository;

    @Resource
    private AiModelConfigRepository modelConfigRepository;

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private SceneRouteCatalog sceneRouteCatalog;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private OperLogPublisher operLogPublisher;

    @Resource
    private VendorPresetRegistry vendorPresetRegistry;

    // ==================== 提供商 ====================

    /**
     * 提供商列表（含停用项，管理端需要看到全部）。
     */
    public List<AiProviderVO> listProviders() {
        return AiConfigConverter.INSTANCE.toProviderVOList(providerConfigRepository.findAllProviders());
    }

    /**
     * 提供商详情。
     */
    public AiProviderVO getProvider(Long id) {
        return AiConfigConverter.INSTANCE.toProviderVO(requireProvider(id));
    }

    /**
     * 厂商下拉选项：前端新增提供商时选择厂商，自动带出默认接口地址。
     */
    public List<VendorOptionVO> vendorOptions() {
        List<VendorOptionVO> options = new ArrayList<>();
        for (AiVendor vendor : AiVendor.values()) {
            VendorOptionVO vo = new VendorOptionVO();
            vo.setCode(vendor.getCode());
            vo.setDisplayName(vendor.getDisplayName());
            vo.setDefaultBaseUrl(vendor.getDefaultBaseUrl());
            vo.setCustomBaseUrl(vendor.isCustomBaseUrl());
            options.add(vo);
        }
        return options;
    }

    /**
     * 厂商预置模型：新增厂商时可勾选批量创建。
     */
    public List<VendorPresetModelVO> presetModels(String vendorCode) {
        AssertBusiness.assertTrueWithCode(AiVendor.isValid(vendorCode), GenericErrorCode.PARAM_INVALID,
                AiI18nKey.AI_VENDOR_INVALID, vendorCode);
        return vendorPresetRegistry.presetsOf(vendorCode);
    }

    /**
     * 新增提供商；{@code defaultProvider=true} 时先把旧的默认标记清掉，全局始终最多一个默认。
     */
    @Transactional
    public Long createProvider(AiProviderCreateRequest request) {
        String code = request.getProviderCode();
        AssertBusiness.assertFalseWithCode(providerConfigRepository.existsByCode(code), GenericErrorCode.RESOURCE_ALREADY_EXISTS,
                AiI18nKey.AI_PROVIDER_CODE_EXISTS, code);
        boolean asDefault = Boolean.TRUE.equals(request.getDefaultProvider());
        boolean enabled = !Boolean.FALSE.equals(request.getEnabled());
        AssertBusiness.assertTrueWithCode(!asDefault || enabled, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_PROVIDER_DEFAULT_MUST_ENABLED);
        String vendorCode = AiVendor.of(request.getVendor()).getCode();
        validateVendorParams(vendorCode, request.getVendorParams());
        if (asDefault) {
            providerConfigRepository.clearDefault();
        }
        AiProviderConfig config = AiProviderConfig.create(code, request.getDisplayName(), request.getBaseUrl(),
                request.getModel(), request.getApiKey(),
                enabled, asDefault,
                intOrDefault(request.getTimeoutMs(), DEFAULT_TIMEOUT_MS),
                intOrDefault(request.getMaxRetries(), DEFAULT_MAX_RETRIES),
                intOrDefault(request.getInputPricePer1k(), 0),
                intOrDefault(request.getOutputPricePer1k(), 0),
                request.getRemark(), 1L,
                vendorCode,
                intOrDefault(request.getSortOrder(), 0),
                intOrDefault(request.getWeight(), AiProviderConfig.DEFAULT_WEIGHT),
                request.getVendorParams());
        Long id = providerConfigRepository.save(config);
        createPresetModels(id, vendorCode, request.getPresetModels());
        refreshConfig("新增提供商");
        publishAudit("新增 AI 提供商", Map.of("providerId", id, "providerCode", code));
        log.info("AI 提供商已创建: id={}, code={}", id, code);
        return id;
    }

    /**
     * 编辑提供商；{@code apiKey} 留空表示不改密钥。
     */
    @Transactional
    public void updateProvider(AiProviderUpdateRequest request) {
        AiProviderConfig config = requireProvider(request.getId());
        boolean enabled = request.getEnabled() == null ? config.isEnabled() : request.getEnabled();
        boolean wantDefault = request.getDefaultProvider() == null
                ? config.isDefaultProvider() : request.getDefaultProvider();
        AssertBusiness.assertTrueWithCode(!wantDefault || enabled, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_PROVIDER_DEFAULT_MUST_ENABLED);
        AssertBusiness.assertTrueWithCode(!config.isDefaultProvider() || (enabled && wantDefault),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_PROVIDER_DEFAULT_CANNOT_DISABLE);
        validateVendorParams(config.getVendor(), request.getVendorParams());
        if (wantDefault && !config.isDefaultProvider()) {
            providerConfigRepository.clearDefault();
        }
        config.updateInfo(request.getDisplayName(), request.getBaseUrl(), request.getModel(), request.getApiKey(),
                enabled,
                intOrDefault(request.getTimeoutMs(), config.getTimeoutMs()),
                intOrDefault(request.getMaxRetries(), config.getMaxRetries()),
                intOrDefault(request.getInputPricePer1k(), config.getInputPricePer1k()),
                intOrDefault(request.getOutputPricePer1k(), config.getOutputPricePer1k()),
                request.getRemark(),
                intOrDefault(request.getSortOrder(), config.getSortOrder()),
                intOrDefault(request.getWeight(), config.getWeight()),
                request.getVendorParams());
        config.changeDefault(wantDefault);
        providerConfigRepository.update(config);
        refreshConfig("编辑提供商");
        publishAudit("编辑 AI 提供商", Map.of("providerId", config.getId(), "providerCode", config.getProviderCode()));
        log.info("AI 提供商已更新: id={}, code={}, version={}", config.getId(), config.getProviderCode(),
                config.getConfigVersion());
    }

    /**
     * 删除提供商：先拦「仍被场景路由引用」，否则删完调用直接报 provider 不可用，现场很难查。
     */
    @Transactional
    public void deleteProvider(Long id) {
        AiProviderConfig config = requireProvider(id);
        List<String> usedScenes = new ArrayList<>();
        for (AiSceneRoute route : sceneRouteRepository.findAllRoutes()) {
            if (config.getProviderCode().equals(route.getProviderCode())
                    || config.getProviderCode().equals(route.getFallbackCode())) {
                usedScenes.add(route.getSceneCode());
            }
        }
        AssertBusiness.assertTrueWithCode(usedScenes.isEmpty(), GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_PROVIDER_IN_USE, String.join(", ", usedScenes));
        AssertBusiness.assertTrueWithCode(modelConfigRepository.findByProviderId(config.getId()).isEmpty(),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_PROVIDER_HAS_MODELS);
        providerConfigRepository.removeById(id);
        refreshConfig("删除提供商");
        publishAudit("删除 AI 提供商", Map.of("providerId", id, "providerCode", config.getProviderCode()));
        log.info("AI 提供商已删除: id={}, code={}", id, config.getProviderCode());
    }

    /**
     * 设为默认提供商（唯一性由这里保证）。
     */
    @Transactional
    public void setDefault(Long id) {
        AiProviderConfig config = requireProvider(id);
        // 停用的 provider 不会被加载，设成默认等于制造一个「有默认但不可用」的假象
        AssertBusiness.assertTrueWithCode(config.isEnabled(), GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, config.getProviderCode());
        providerConfigRepository.clearDefault();
        config.changeDefault(true);
        providerConfigRepository.update(config);
        refreshConfig("设置默认提供商");
        publishAudit("设置默认 AI 提供商", Map.of("providerId", id, "providerCode", config.getProviderCode()));
        log.info("AI 默认提供商已切换: id={}, code={}", id, config.getProviderCode());
    }

    /**
     * 连通性测试：用库里这套配置真打一次模型，只回 1 个 token。
     * <p>
     * 结果写回 {@code health_status} / {@code last_check_time}（纯展示，不动 config_version）；
     * 失败会落 FAIL 状态并抛业务异常（HTTP 200 + 业务码），第三方异常原文只进服务端日志，不回传前端。
     */
    public AiProviderVO testProvider(Long id) {
        AiProviderConfig config = requireProvider(id);
        boolean success;
        try {
            chatClientRegistry.ping(config);
            success = true;
            log.info("AI 提供商连通性测试成功: code={}", config.getProviderCode());
        } catch (RuntimeException e) {
            success = false;
            log.warn("AI 提供商连通性测试失败: code={}", config.getProviderCode(), e);
        }
        String health = success ? AiProviderConfig.HealthStatus.OK : AiProviderConfig.HealthStatus.FAIL;
        config.markHealth(health, LocalDateTime.now());
        providerConfigRepository.updateHealth(config.getId(), health, config.getLastCheckTime());
        publishAudit("测试 AI 提供商连通性", Map.of("providerId", id, "providerCode", config.getProviderCode(),
                "health", health));
        AssertBusiness.assertTrue(success, AiI18nKey.AI_PROVIDER_TEST_FAILED);
        return AiConfigConverter.INSTANCE.toProviderVO(config);
    }

    // ==================== 模型配置 ====================

    /** EMBEDDING 模型唯一启用校验的分布式锁 key（管理端低频写，锁内校验 + 事务提交后再释放） */
    private static final String EMBEDDING_ENABLED_LOCK_KEY = "ai:model:embedding:enabled";

    /** 模型配置列表（含停用项） */
    public List<AiModelVO> listModels() {
        return AiConfigConverter.INSTANCE.toModelVOList(modelConfigRepository.findAllModels());
    }

    /** 新增模型配置（CHAT 直接开事务；EMBEDDING 在分布式锁内完成「唯一启用校验 + 提交」，避免并发双启用） */
    public Long createModel(AiModelSaveRequest request) {
        String modelType = AiModelConfig.normalizeType(request.getModelType());
        if (AiModelConfig.TYPE_EMBEDDING.equals(modelType)) {
            return withEmbeddingLock(() -> transactionTemplate.execute(status -> doCreateModel(request, modelType)));
        }
        return transactionTemplate.execute(status -> doCreateModel(request, modelType));
    }

    private Long doCreateModel(AiModelSaveRequest request, String modelType) {
        Long providerId = request.getProviderId();
        String modelCode = request.getModelCode();
        AiProviderConfig provider = providerConfigRepository.findById(providerId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_MODEL_PROVIDER_NOT_FOUND, String.valueOf(providerId)));
        String providerCode = provider.getProviderCode();
        AssertBusiness.assertFalseWithCode(modelConfigRepository.existsByProviderIdAndModel(providerId, modelCode),
                GenericErrorCode.RESOURCE_ALREADY_EXISTS, AiI18nKey.AI_MODEL_EXISTS, modelCode);
        validateVendorParams(provider.getVendor(), request.getVendorParams());

        boolean isEmbedding = AiModelConfig.TYPE_EMBEDDING.equals(modelType);
        boolean enabled = !Boolean.FALSE.equals(request.getEnabled());
        int contextWindow = intOrDefault(request.getContextWindowTokens(), AiModelConfig.DEFAULT_CONTEXT_WINDOW_TOKENS);
        int triggerTokens = intOrDefault(request.getSummaryTriggerTokens(), AiModelConfig.DEFAULT_SUMMARY_TRIGGER_TOKENS);
        boolean summaryEnabled = !isEmbedding && !Boolean.FALSE.equals(request.getSummaryEnabled());
        Integer embeddingDimension = null;
        int embeddingPrice = 0;
        if (isEmbedding) {
            if (enabled) {
                assertNoOtherEnabledEmbedding(null);
            }
            embeddingDimension = AiModelConfig.EMBEDDING_DIMENSION;
            embeddingPrice = intOrDefault(request.getEmbeddingPricePer1k(), 0);
        } else {
            validateSummaryTrigger(summaryEnabled, triggerTokens, contextWindow);
        }
        AiModelConfig config = AiModelConfig.create(modelType, providerId, modelCode, request.getDisplayName(),
                enabled,
                isEmbedding ? AiModelConfig.DEFAULT_CONTEXT_WINDOW_TOKENS : contextWindow,
                intOrDefault(request.getContextMessages(), AiModelConfig.DEFAULT_CONTEXT_MESSAGES),
                intOrDefault(request.getMaxModelCallsPerRun(), AiModelConfig.DEFAULT_MAX_MODEL_CALLS_PER_RUN),
                summaryEnabled,
                triggerTokens,
                intOrDefault(request.getSummaryKeepMessages(), AiModelConfig.DEFAULT_SUMMARY_KEEP_MESSAGES),
                intOrDefault(request.getSummaryCharsPerToken(), AiModelConfig.DEFAULT_SUMMARY_CHARS_PER_TOKEN),
                embeddingDimension,
                embeddingPrice,
                request.getRemark(),
                intOrDefault(request.getSortOrder(), 0),
                intOrDefault(request.getWeight(), AiModelConfig.DEFAULT_WEIGHT),
                request.getVendorParams());
        Long id = modelConfigRepository.save(config);
        refreshConfig("新增模型配置");
        publishAudit("新增 AI 模型配置", Map.of("modelId", id, "providerCode", providerCode,
                "modelCode", modelCode, "modelType", modelType));
        log.info("AI 模型配置已创建: id={}, type={}, provider={}, model={}", id, modelType, providerCode, modelCode);
        return id;
    }

    /** 编辑模型配置（provider/model/类型不可改） */
    public void updateModel(AiModelSaveRequest request) {
        AiModelConfig existing = requireModel(request.getId());
        if (existing.isEmbedding()) {
            withEmbeddingLock(() -> transactionTemplate.execute(status -> {
                doUpdateModel(request);
                return null;
            }));
            return;
        }
        transactionTemplate.execute(status -> {
            doUpdateModel(request);
            return null;
        });
    }

    private void doUpdateModel(AiModelSaveRequest request) {
        AiModelConfig config = requireModel(request.getId());
        String vendorCode = providerConfigRepository.findById(config.getProviderId())
                .map(AiProviderConfig::getVendor)
                .orElse(AiVendor.CUSTOM.getCode());
        validateVendorParams(vendorCode, request.getVendorParams());
        boolean enabled = request.getEnabled() == null ? config.isEnabled() : request.getEnabled();
        int sortOrder = intOrDefault(request.getSortOrder(), config.getSortOrder());
        int weight = intOrDefault(request.getWeight(), config.getWeight());
        if (config.isEmbedding()) {
            if (enabled) {
                assertNoOtherEnabledEmbedding(config.getId());
            }
            config.updateInfo(request.getDisplayName(), enabled,
                    config.getContextWindowTokens(), config.getContextMessages(),
                    config.getMaxModelCallsPerRun(),
                    config.isSummaryEnabled(), config.getSummaryTriggerTokens(),
                    config.getSummaryKeepMessages(), config.getSummaryCharsPerToken(),
                    AiModelConfig.EMBEDDING_DIMENSION,
                    intOrDefault(request.getEmbeddingPricePer1k(), config.getEmbeddingPricePer1k()),
                    request.getRemark(), sortOrder, weight, request.getVendorParams());
        } else {
            boolean summaryEnabled = request.getSummaryEnabled() == null
                    ? config.isSummaryEnabled() : request.getSummaryEnabled();
            int contextWindow = intOrDefault(request.getContextWindowTokens(), config.getContextWindowTokens());
            int triggerTokens = intOrDefault(request.getSummaryTriggerTokens(), config.getSummaryTriggerTokens());
            validateSummaryTrigger(summaryEnabled, triggerTokens, contextWindow);
            config.updateInfo(request.getDisplayName(), enabled,
                    contextWindow,
                    intOrDefault(request.getContextMessages(), config.getContextMessages()),
                    intOrDefault(request.getMaxModelCallsPerRun(), config.getMaxModelCallsPerRun()),
                    summaryEnabled,
                    triggerTokens,
                    intOrDefault(request.getSummaryKeepMessages(), config.getSummaryKeepMessages()),
                    intOrDefault(request.getSummaryCharsPerToken(), config.getSummaryCharsPerToken()),
                    null,
                    0,
                    request.getRemark(), sortOrder, weight, request.getVendorParams());
        }
        modelConfigRepository.update(config);
        refreshConfig("编辑模型配置");
        publishAudit("编辑 AI 模型配置", Map.of("modelId", config.getId(),
                "providerCode", config.getProviderCode(), "modelCode", config.getModelCode()));
        log.info("AI 模型配置已更新: id={}, type={}, provider={}, model={}, version={}", config.getId(),
                config.getModelType(), config.getProviderCode(), config.getModelCode(), config.getConfigVersion());
    }

    /** 删除模型配置（仅逻辑删除，不影响历史账本） */
    @Transactional
    public void deleteModel(Long id) {
        AiModelConfig config = requireModel(id);
        modelConfigRepository.removeById(id);
        refreshConfig("删除模型配置");
        publishAudit("删除 AI 模型配置", Map.of("modelId", id,
                "providerCode", config.getProviderCode(), "modelCode", config.getModelCode()));
        log.info("AI 模型配置已删除: id={}, provider={}, model={}", id,
                config.getProviderCode(), config.getModelCode());
    }

    /**
     * EMBEDDING 全局只允许启用一条（代码判断，管理端低频写）。
     * 检查范围包含停用项之外的所有未删除配置；更新时排除自身。
     */
    private void assertNoOtherEnabledEmbedding(Long excludeId) {
        for (AiModelConfig model : modelConfigRepository.findAllModels()) {
            if (model.isEmbedding() && model.isEnabled()
                    && (excludeId == null || !excludeId.equals(model.getId()))) {
                throw BusinessFaultException.of(AiI18nKey.AI_EMBEDDING_MULTIPLE_ENABLED);
            }
        }
    }

    /**
     * 在分布式锁内执行 EMBEDDING 写操作：锁包住整个事务（含提交），避免「校验通过但尚未提交」被另一实例读到旧状态。
     * 等锁 3 秒仍拿不到按忙返回，提示稍后再试。
     */
    private <T> T withEmbeddingLock(Supplier<T> task) {
        return RedisUtil.attemptInWatchdogLock(EMBEDDING_ENABLED_LOCK_KEY, 3000L, task, () -> {
            throw BusinessFaultException.of(AiI18nKey.AI_EMBEDDING_LOCK_BUSY);
        });
    }

    // ==================== 场景路由 ====================

    /**
     * 路由列表。
     */
    public List<AiSceneRouteVO> listRoutes() {
        return AiConfigConverter.INSTANCE.toRouteVOList(sceneRouteRepository.findAllRoutes());
    }

    /**
     * 可选场景（下拉用）：场景编码与中文名只在枚举里维护一份。
     */
    public List<Map<String, String>> sceneOptions() {
        List<Map<String, String>> options = new ArrayList<>();
        for (AiScene scene : AiScene.values()) {
            options.add(Map.of("code", scene.getCode(),
                    "name", AiScene.displayNameOf(scene.getCode())));
        }
        return options;
    }

    /**
     * 保存路由：{@code id} 为空即新建，一个场景最多一条。
     */
    @Transactional
    public Long saveRoute(AiSceneRouteSaveRequest request) {
        String providerCode = request.getProviderCode();
        AssertBusiness.assertTrueWithCode(providerConfigRepository.existsByCode(providerCode), GenericErrorCode.RESOURCE_NOT_FOUND,
                AiI18nKey.AI_ROUTE_PROVIDER_NOT_FOUND, providerCode);
        AssertBusiness.assertTrueWithCode(!StringUtils.hasText(request.getFallbackCode()) || providerConfigRepository.existsByCode(request.getFallbackCode()), GenericErrorCode.RESOURCE_NOT_FOUND,
                AiI18nKey.AI_ROUTE_FALLBACK_NOT_FOUND, request.getFallbackCode());

        Long id;
        if (request.getId() == null) {
            String sceneCode = request.getSceneCode();
            AssertBusiness.assertFalseWithCode(sceneRouteRepository.existsBySceneCode(sceneCode), GenericErrorCode.RESOURCE_ALREADY_EXISTS,
                    AiI18nKey.AI_ROUTE_EXISTS, sceneCode);
            id = sceneRouteRepository.save(AiSceneRoute.create(sceneCode, providerCode, request.getFallbackCode(),
                    request.getModelOverride(), request.getTemperature(), request.getMaxTokens(),
                    request.getDailyQuota()));
        } else {
            AiSceneRoute route = requireRoute(request.getId());
            route.updateInfo(providerCode, request.getFallbackCode(), request.getModelOverride(),
                    request.getTemperature(), request.getMaxTokens(), request.getDailyQuota());
            sceneRouteRepository.update(route);
            id = route.getId();
        }
        refreshConfig("保存场景路由");
        publishAudit("保存 AI 场景路由", Map.of("routeId", id, "providerCode", providerCode));
        log.info("AI 场景路由已保存: id={}, provider={}", id, providerCode);
        return id;
    }

    /**
     * 删除路由：删掉后该场景回落到 DEFAULT 或注册表默认 provider，属正常兜底路径。
     */
    @Transactional
    public void deleteRoute(Long id) {
        AiSceneRoute route = requireRoute(id);
        sceneRouteRepository.removeById(id);
        refreshConfig("删除场景路由");
        publishAudit("删除 AI 场景路由", Map.of("routeId", id, "sceneCode", route.getSceneCode()));
        log.info("AI 场景路由已删除: id={}, scene={}", id, route.getSceneCode());
    }

    // ==================== 内部 ====================

    private AiProviderConfig requireProvider(Long id) {
        return providerConfigRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AiI18nKey.AI_PROVIDER_NOT_FOUND));
    }

    private AiSceneRoute requireRoute(Long id) {
        return sceneRouteRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AiI18nKey.AI_ROUTE_NOT_FOUND));
    }

    /**
     * 快捷加模型：新增厂商时按预置清单批量创建 CHAT 模型；已存在的编码跳过，不报错。
     */
    private void createPresetModels(Long providerId, String vendorCode, List<String> presetModels) {
        if (presetModels == null || presetModels.isEmpty()) {
            return;
        }
        int index = 0;
        for (String modelCode : presetModels) {
            index++;
            if (modelConfigRepository.existsByProviderIdAndModel(providerId, modelCode)) {
                continue;
            }
            VendorPresetModelVO preset = vendorPresetRegistry.find(vendorCode, modelCode).orElse(null);
            AiModelConfig model = AiModelConfig.create(AiModelConfig.TYPE_CHAT, providerId, modelCode,
                    preset == null ? modelCode : preset.getDisplayName(), true,
                    preset == null ? AiModelConfig.DEFAULT_CONTEXT_WINDOW_TOKENS : preset.getContextWindowTokens(),
                    AiModelConfig.DEFAULT_CONTEXT_MESSAGES,
                    AiModelConfig.DEFAULT_MAX_MODEL_CALLS_PER_RUN,
                    true,
                    AiModelConfig.DEFAULT_SUMMARY_TRIGGER_TOKENS,
                    AiModelConfig.DEFAULT_SUMMARY_KEEP_MESSAGES,
                    AiModelConfig.DEFAULT_SUMMARY_CHARS_PER_TOKEN,
                    null, 0, null,
                    index, AiModelConfig.DEFAULT_WEIGHT, AiModelConfig.DEFAULT_VENDOR_PARAMS);
            modelConfigRepository.save(model);
        }
    }

    /**
     * 厂商参数校验：按 {@link VendorParams} 反序列化，失败即视为非法（字段类型不匹配等；未声明字段直接忽略）。
     */
    private void validateVendorParams(String vendorCode, String vendorParams) {
        if (!StringUtils.hasText(vendorParams)) {
            return;
        }
        boolean valid = true;
        try {
            JacksonJsonUtil.fromJson(vendorParams, VendorParams.class);
        } catch (RuntimeException e) {
            valid = false;
            log.warn("AI 厂商参数解析失败: vendor={}, params={}", vendorCode, vendorParams, e);
        }
        AssertBusiness.assertTrueWithCode(valid, GenericErrorCode.PARAM_INVALID, AiI18nKey.AI_VENDOR_PARAMS_INVALID);
    }

    /** 启用了摘要压缩时，触发阈值必须小于上下文窗口，否则会话会在触发前就超出窗口 */
    private void validateSummaryTrigger(boolean summaryEnabled, int triggerTokens, int contextWindow) {
        AssertBusiness.assertTrueWithCode(!summaryEnabled || triggerTokens < contextWindow,
                GenericErrorCode.PARAM_INVALID, AiI18nKey.AI_MODEL_TRIGGER_EXCEEDS_WINDOW, triggerTokens, contextWindow);
    }

    private AiModelConfig requireModel(Long id) {
        return modelConfigRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AiI18nKey.AI_MODEL_NOT_FOUND));
    }

    /**
     * 配置已落库：通知所有实例刷新缓存。
     * <p>
     * 正式路径交给 {@link CacheSyncPublisher#publishCacheClean}：它默认 {@code afterTransaction=true}，
     * 存在事务同步时注册 {@code afterCommit} 才写 Stream，不会在事务提交前让其他实例回源读到旧值。
     * 没有 publisher 的兜底路径同样要等当前事务提交后再失效本机缓存，避免并发读回源把旧值写回 Caffeine。
     */
    private void refreshConfig(String action) {
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            Runnable localRefresh = () -> {
                providerCatalog.refresh();
                sceneRouteCatalog.refresh();
                modelCatalog.refresh();
                log.info("缓存同步未启用，已刷新本机 AI 配置: {}", action);
            };
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        localRefresh.run();
                    }
                });
            } else {
                localRefresh.run();
            }
            return;
        }
        publisher.publishCacheClean(AiCacheSync.TYPE, AiCacheSync.SUB_TYPE, AiCacheSync.CACHE_KEY);
        log.info("已广播 AI 配置变更: {}", action);
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("ai")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }

    private static int intOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }
}
