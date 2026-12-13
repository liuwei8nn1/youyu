package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.AiProviderCreateRequest;
import com.youyu.ai.application.dto.AiProviderUpdateRequest;
import com.youyu.ai.application.dto.AiSceneRouteSaveRequest;
import com.youyu.ai.constant.AiCacheSync;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.ai.infrastructure.external.chat.ChatClientFactory;
import com.youyu.ai.infrastructure.external.registry.ProviderRegistry;
import com.youyu.ai.infrastructure.external.registry.SceneRouter;
import com.youyu.ai.interfaces.converter.AiConfigConverter;
import com.youyu.ai.interfaces.vo.AiProviderVO;
import com.youyu.ai.interfaces.vo.AiSceneRouteVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * AI 配置管理应用服务（管理端读写）
 * <p>
 * 写路径统一是「落库 → 发缓存同步广播 → 记操作日志」：
 * <ul>
 *   <li>密钥只在写入时出现明文，落库由 {@code @EncryptedField} 加密，读接口只回掩码；</li>
 *   <li>任何影响客户端构建的变更都会让 {@code config_version} +1，
 *       {@code ProviderRegistry} / {@code SceneRouter} 收到 {@code ai:config} 广播后重载快照；</li>
 *   <li>缓存同步未启用时（本地关掉 Redis Stream 的场景）退化为直接刷新本机注册表，
 *       保证「管理端改完立刻生效」这件事不依赖中间件可用性。</li>
 * </ul>
 */
@Slf4j
@Service
public class AiConfigApplicationService {

    /** 连通性测试用的最小提示词，不产生业务含义 */
    private static final String PING_PROMPT = "ping";

    /** 连通性测试只让它回 1 个 token，少花钱 */
    private static final int PING_MAX_TOKENS = 1;

    private static final int DEFAULT_TIMEOUT_MS = 30_000;
    private static final int DEFAULT_MAX_RETRIES = 2;

    @Resource
    private AiProviderConfigRepository providerConfigRepository;

    @Resource
    private AiSceneRouteRepository sceneRouteRepository;

    @Resource
    private ChatClientFactory chatClientFactory;

    @Resource
    private ProviderRegistry providerRegistry;

    @Resource
    private SceneRouter sceneRouter;

    @Resource
    private ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;

    @Resource
    private OperLogPublisher operLogPublisher;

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
     * 新增提供商；{@code defaultProvider=true} 时先把旧的默认标记清掉，全局始终最多一个默认。
     */
    @Transactional
    public Long createProvider(AiProviderCreateRequest request) {
        String code = request.getProviderCode();
        if (providerConfigRepository.existsByCode(code)) {
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_PROVIDER_CODE_EXISTS, new Object[] { code }));
        }
        boolean asDefault = Boolean.TRUE.equals(request.getDefaultProvider());
        if (asDefault) {
            providerConfigRepository.clearDefault();
        }
        AiProviderConfig config = AiProviderConfig.create(code, request.getDisplayName(), request.getBaseUrl(),
                request.getModel(), request.getApiKey(),
                !Boolean.FALSE.equals(request.getEnabled()), asDefault,
                intOrDefault(request.getTimeoutMs(), DEFAULT_TIMEOUT_MS),
                intOrDefault(request.getMaxRetries(), DEFAULT_MAX_RETRIES),
                intOrDefault(request.getInputPricePer1k(), 0),
                intOrDefault(request.getOutputPricePer1k(), 0),
                request.getRemark());
        Long id = providerConfigRepository.save(config);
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
        boolean wantDefault = Boolean.TRUE.equals(request.getDefaultProvider());
        if (wantDefault && !config.isDefaultProvider()) {
            providerConfigRepository.clearDefault();
        }
        config.updateInfo(request.getDisplayName(), request.getBaseUrl(), request.getModel(), request.getApiKey(),
                !Boolean.FALSE.equals(request.getEnabled()),
                intOrDefault(request.getTimeoutMs(), config.getTimeoutMs()),
                intOrDefault(request.getMaxRetries(), config.getMaxRetries()),
                intOrDefault(request.getInputPricePer1k(), config.getInputPricePer1k()),
                intOrDefault(request.getOutputPricePer1k(), config.getOutputPricePer1k()),
                request.getRemark());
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
        if (!usedScenes.isEmpty()) {
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_PROVIDER_IN_USE, new Object[] { String.join(", ", usedScenes) }));
        }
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
        if (!config.isEnabled()) {
            // 停用的 provider 不会被加载，设成默认等于制造一个「有默认但不可用」的假象
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, new Object[] { config.getProviderCode() }));
        }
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
     * 结果写回 {@code health_status} / {@code last_check_time}（纯展示，不动 config_version），
     * 失败不抛异常 —— 页面要展示失败原因，而不是弹一个 500。
     */
    public AiProviderVO testProvider(Long id) {
        AiProviderConfig config = requireProvider(id);
        String health;
        String failReason = null;
        try {
            ChatClient client = chatClientFactory.create(config);
            // Spring AI 2.0 的 ChatClientRequestSpec#options 收的是 Builder，不是已 build 的 Options
            ChatResponse chatResponse = client.prompt().user(PING_PROMPT)
                    .options(ChatOptions.builder().maxTokens(PING_MAX_TOKENS))
                    .call().chatResponse();
            log.info("AI 提供商连通性测试成功: code={}, response={}", config.getProviderCode(), chatResponse);
            health = AiProviderConfig.HealthStatus.OK;
        } catch (RuntimeException e) {
            health = AiProviderConfig.HealthStatus.FAIL;
            failReason = e.getMessage();
            log.warn("AI 提供商连通性测试失败: code={}", config.getProviderCode(), e);
        }
        config.markHealth(health, LocalDateTime.now());
        providerConfigRepository.updateHealth(config.getId(), health, config.getLastCheckTime());
        publishAudit("测试 AI 提供商连通性", Map.of("providerId", id, "providerCode", config.getProviderCode(),
                "health", health));
        if (failReason != null) {
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_PROVIDER_TEST_FAILED, new Object[] { failReason }));
        }
        return AiConfigConverter.INSTANCE.toProviderVO(config);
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
        if (!providerConfigRepository.existsByCode(providerCode)) {
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_ROUTE_PROVIDER_NOT_FOUND, new Object[] { providerCode }));
        }
        if (StringUtils.hasText(request.getFallbackCode())
                && !providerConfigRepository.existsByCode(request.getFallbackCode())) {
            throw new DomainException(Result.BUSINESS_ERROR,
                    I18N.msg(AiI18nKey.AI_ROUTE_FALLBACK_NOT_FOUND, new Object[] { request.getFallbackCode() }));
        }

        Long id;
        if (request.getId() == null) {
            String sceneCode = request.getSceneCode();
            if (sceneRouteRepository.existsBySceneCode(sceneCode)) {
                throw new DomainException(Result.BUSINESS_ERROR,
                        I18N.msg(AiI18nKey.AI_ROUTE_EXISTS, new Object[] { sceneCode }));
            }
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
                .orElseThrow(() -> new DomainException(Result.BUSINESS_ERROR,
                        I18N.msg(AiI18nKey.AI_PROVIDER_NOT_FOUND)));
    }

    private AiSceneRoute requireRoute(Long id) {
        return sceneRouteRepository.findById(id)
                .orElseThrow(() -> new DomainException(Result.BUSINESS_ERROR,
                        I18N.msg(AiI18nKey.AI_ROUTE_NOT_FOUND)));
    }

    /**
     * 配置已落库：广播给所有实例；广播通道不可用时退化为只刷本机，避免改完不生效。
     */
    private void refreshConfig(String action) {
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            providerRegistry.refresh();
            sceneRouter.refresh();
            log.info("缓存同步未启用，已直接刷新本机 AI 配置: {}", action);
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
