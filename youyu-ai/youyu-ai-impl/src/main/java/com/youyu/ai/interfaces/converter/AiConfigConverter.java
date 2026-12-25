package com.youyu.ai.interfaces.converter;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.interfaces.vo.AiModelVO;
import com.youyu.ai.interfaces.vo.AiProviderVO;
import com.youyu.ai.interfaces.vo.AiSceneRouteVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;

/**
 * AI 配置视图转换器（管理端读模型）
 * <p>
 * 密钥只走掩码：{@code apiKey} 明文字段不出现在 VO 里，映射时必须显式忽略或用表达式生成掩码，
 * 免得哪天加了同名字段被自动映射把明文带出去。
 */
@Mapper
public interface AiConfigConverter {

    AiConfigConverter INSTANCE = Mappers.getMapper(AiConfigConverter.class);

    /**
     * 提供商 → 视图：只输出掩码，不输出明文。
     */
    @Mapping(target = "isDefault", expression = "java(toFlag(config.isDefaultProvider()))")
    @Mapping(target = "enabled", expression = "java(toFlag(config.isEnabled()))")
    @Mapping(target = "maskedApiKey", expression = "java(config.maskedApiKey())")
    @Mapping(target = "hasApiKey", expression = "java(!config.maskedApiKey().isEmpty())")
    @Mapping(target = "vendorDisplayName",
            expression = "java(com.youyu.ai.api.constant.AiVendor.of(config.getVendor()).getDisplayName())")
    AiProviderVO toProviderVO(AiProviderConfig config);

    List<AiProviderVO> toProviderVOList(List<AiProviderConfig> configs);

    /**
     * 模型配置 → 视图：布尔字段统一转 0/1。
     */
    @Mapping(target = "enabled", expression = "java(toFlag(config.isEnabled()))")
    @Mapping(target = "summaryEnabled", expression = "java(toFlag(config.isSummaryEnabled()))")
    AiModelVO toModelVO(AiModelConfig config);

    List<AiModelVO> toModelVOList(List<AiModelConfig> configs);

    /**
     * 场景路由 → 视图：补充场景中文名，前端下拉直接展示。
     * <p>
     * {@code sceneCode} 必须显式走表达式：MapStruct 会把同签名（String → String）的 default 方法
     * 当成通用转换器，曾把 {@code sceneCode} 也换成了中文名。
     */
    @Mapping(target = "sceneCode", expression = "java(route.getSceneCode())")
    @Mapping(target = "sceneName",
            expression = "java(com.youyu.ai.domain.model.AiScene.displayNameOf(route.getSceneCode()))")
    AiSceneRouteVO toRouteVO(AiSceneRoute route);

    List<AiSceneRouteVO> toRouteVOList(List<AiSceneRoute> routes);

    /**
     * 布尔到 0/1：库里存 SMALLINT，VO 也按 0/1 给前端，避免前后端两套语义。
     */
    default Integer toFlag(boolean value) {
        return value ? 1 : 0;
    }
}
