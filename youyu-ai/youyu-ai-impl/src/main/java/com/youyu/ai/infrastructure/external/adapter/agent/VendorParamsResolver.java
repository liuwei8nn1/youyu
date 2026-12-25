package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.ai.api.constant.AiVendor;
import com.youyu.ai.api.constant.vendor.VendorParams;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.common.util.JacksonJsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 厂商参数解析与合并。
 * <p>
 * 优先级：模型级 {@code vendor_params} 覆盖厂商级 {@code vendor_params}，
 * 都为空时回落到 {@link AiVendor} 枚举里的默认值；枚举也没有才走通用兜底扫描。
 * <p>
 * 所有厂商共用 {@link VendorParams} 一个类，解析失败一律回落空参数，不阻断调用。
 */
@Slf4j
final class VendorParamsResolver {

    private VendorParamsResolver() {
    }

    /** 解析厂商级参数；为空或解析失败返回空参数对象（不阻断调用） */
    static VendorParams ofProvider(AiProviderConfig config) {
        if (config == null) {
            return new VendorParams();
        }
        return parse(config.getVendor(), config.getVendorParams());
    }

    /** 解析模型级参数 */
    static VendorParams ofModel(AiProviderConfig config, AiModelConfig model) {
        if (model == null) {
            return new VendorParams();
        }
        return parse(config == null ? AiVendor.CUSTOM.getCode() : config.getVendor(), model.getVendorParams());
    }

    /**
     * 用 override 的非空字段覆盖 target。
     * <p>
     * {@link VendorParams} 新增字段后要在这里补一行，否则模型级配置对该字段不生效。
     */
    static void merge(VendorParams target, VendorParams override) {
        if (target == null || override == null) {
            return;
        }
        if (StringUtils.hasText(override.getReasoningKey())) {
            target.setReasoningKey(override.getReasoningKey());
        }
        if (StringUtils.hasText(override.getReasoningMode())) {
            target.setReasoningMode(override.getReasoningMode());
        }
        if (override.getStreamUsage() != null) {
            target.setStreamUsage(override.getStreamUsage());
        }
        if (override.getEnableThinking() != null) {
            target.setEnableThinking(override.getEnableThinking());
        }
        if (override.getTopK() != null) {
            target.setTopK(override.getTopK());
        }
        if (override.getExtra() != null && !override.getExtra().isEmpty()) {
            target.setExtra(override.getExtra());
        }
    }

    /** 生效的思考字段：参数声明 > 厂商默认；都没有返回 null（走兜底扫描） */
    static String reasoningKey(AiVendor vendor, VendorParams params) {
        if (params != null && StringUtils.hasText(params.getReasoningKey())) {
            return params.getReasoningKey();
        }
        return vendor == null ? null : vendor.getDefaultReasoningKey();
    }

    /** 生效的思考口径：参数声明 > 厂商默认；都没有返回 null（按前缀去重启发式处理） */
    static String reasoningMode(AiVendor vendor, VendorParams params) {
        if (params != null && StringUtils.hasText(params.getReasoningMode())) {
            return params.getReasoningMode().trim().toUpperCase(Locale.ROOT);
        }
        return vendor == null || vendor.getDefaultReasoningMode() == null
                ? null : vendor.getDefaultReasoningMode().name();
    }

    private static VendorParams parse(String vendorCode, String json) {
        if (!StringUtils.hasText(json)) {
            return new VendorParams();
        }
        try {
            return JacksonJsonUtil.fromJson(json, VendorParams.class);
        } catch (RuntimeException e) {
            log.warn("AI 厂商参数解析失败，按空参数处理: vendor={}", vendorCode, e);
            return new VendorParams();
        }
    }
}
