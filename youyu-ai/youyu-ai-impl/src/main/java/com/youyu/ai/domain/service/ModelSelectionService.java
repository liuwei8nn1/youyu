package com.youyu.ai.domain.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.ai.domain.model.SceneRouteTarget;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 模型选择服务：把「业务场景 / 指定模型 ID」解析成「启用 CHAT 模型 + 可用提供商」。
 * <p>
 * 不设默认厂商与默认模型。自动模式（未指定模型）的确定性规则：
 * 场景路由（场景本身 → DEFAULT）命中且其模型当前可用则用路由指定的模型；
 * 否则按模型排序/权重取第一个启用 CHAT 模型（select + 排序）。
 */
@Slf4j
@Service
public class ModelSelectionService {

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private SceneRouteCatalog sceneRouteCatalog;

    /**
     * 解析场景路由配置（只返回模型引用与参数覆盖）。
     */
    public SceneRouteTarget resolveRoute(AiScene scene) {
        AiSceneRoute sceneRoute = sceneRouteCatalog.find(scene.getCode());
        AiSceneRoute defaultRoute = scene == AiScene.DEFAULT ? null
                : sceneRouteCatalog.find(AiScene.DEFAULT.getCode());
        return SceneRoutePolicy.resolve(scene, sceneRoute, defaultRoute);
    }

    /**
     * 按模型 ID 解析启用 CHAT 模型与其可用提供商；模型不存在/已停用/非 CHAT 直接报错。
     */
    public ResolvedModel requireEnabledChat(Long modelId) {
        AiModelConfig model = modelCatalog.findEnabledChat(modelId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_MODEL_NOT_AVAILABLE));
        return new ResolvedModel(model, providerCatalog.requireById(model.getProviderId()));
    }

    /**
     * 按模型 ID 静默解析；模型停用或提供商不可用返回 empty，不抛异常（入口可用性探测与可选模型列表用）。
     */
    public Optional<ResolvedModel> findEnabledChat(Long modelId) {
        if (modelId == null) {
            return Optional.empty();
        }
        Optional<AiModelConfig> model = modelCatalog.findEnabledChat(modelId);
        if (model.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new ResolvedModel(model.get(), providerCatalog.requireById(model.get().getProviderId())));
        } catch (BusinessFaultException e) {
            log.warn("AI 模型 [{}] 的提供商不可用，跳过: {}", modelId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 按场景解析：场景路由（场景 → DEFAULT）指定模型可用时优先；
     * 未配置或路由模型当前不可用则按排序取第一个启用 CHAT 模型。
     */
    public ResolvedModel resolveScene(AiScene scene) {
        SceneRouteTarget route = resolveRoute(scene);
        if (route.configured()) {
            Optional<ResolvedModel> routed = findEnabledChat(route.modelId());
            if (routed.isPresent()) {
                return routed.get();
            }
            log.warn("AI 场景 [{}] 路由模型 [{}] 当前不可用，按排序选择下一个模型", scene.getCode(), route.modelId());
        }
        return firstEnabledChat();
    }

    /**
     * 自动模式：按模型排序/权重取第一个「启用 CHAT 模型 + 可用提供商」。
     */
    public ResolvedModel firstEnabledChat() {
        List<AiModelConfig> models = modelCatalog.listEnabledChat();
        for (AiModelConfig model : models) {
            try {
                return new ResolvedModel(model, providerCatalog.requireById(model.getProviderId()));
            } catch (BusinessFaultException e) {
                log.warn("AI 模型 [{}] ({}) 的提供商不可用，继续尝试下一个: {}",
                        model.getId(), model.getModelCode(), e.getMessage());
            }
        }
        throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                AiI18nKey.AI_MODEL_NOT_CONFIGURED);
    }

    /**
     * 已解析的模型与提供商。
     */
    public record ResolvedModel(AiModelConfig model, AiProviderConfig provider) {

        /** 构造执行目标，单价随模型走 */
        public ChatTarget toTarget(Double temperature, Integer maxTokens) {
            return new ChatTarget(model.getId(), provider.getProviderCode(), model.getModelCode(),
                    temperature, maxTokens, model.getInputPricePer1k(), model.getOutputPricePer1k());
        }
    }
}