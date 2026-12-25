package com.youyu.ai.api.constant;

import java.util.Locale;

/**
 * AI 厂商标识（管理端下拉与后端策略的单一事实源）。
 * <p>
 * 当前底层统一走 OpenAI Chat 兼容协议，因此这里不区分协议类型，只声明「厂商差异」：
 * 默认接口地址、思考内容所在字段与口径。以后真要接 Anthropic / Responses 等
 * 非兼容协议，再加厂商枚举值或独立的协议字段，不在数据库里提前埋列。
 * <p>
 * {@code CUSTOM} 表示自定义 OpenAI 兼容端点：没有默认地址与默认思考字段，全部靠 {@code vendor_params} 声明，
 * 声明缺失时才走通用兜底扫描。
 */
public enum AiVendor {

    DASHSCOPE("DASHSCOPE", "百炼（DashScope）",
            "https://dashscope.aliyuncs.com/compatible-mode/v1",
            "reasoningContent", ReasoningMode.CUMULATIVE, false),

    DEEPSEEK("DEEPSEEK", "DeepSeek",
            "https://api.deepseek.com/v1",
            "reasoningContent", ReasoningMode.CUMULATIVE, false),

    SILICONFLOW("SILICONFLOW", "硅基流动",
            "https://api.siliconflow.cn/v1",
            "reasoningContent", ReasoningMode.CUMULATIVE, false),

    OPENAI("OPENAI", "OpenAI",
            "https://api.openai.com/v1",
            null, null, false),

    /** 自定义 OpenAI 兼容端点：地址、思考字段都由 vendor_params 显式声明 */
    CUSTOM("CUSTOM", "自定义（OpenAI 兼容）",
            null, null, null, true);

    /** 落库值（yy_ai_provider_config.vendor） */
    private final String code;
    /** 管理端展示名 */
    private final String displayName;
    /** 默认接口地址；为空表示必须手填 */
    private final String defaultBaseUrl;
    /** 默认思考字段 key；为空表示该厂商不保证返回思考内容 */
    private final String defaultReasoningKey;
    /** 默认思考内容口径 */
    private final ReasoningMode defaultReasoningMode;
    /** 是否允许自定义接口地址 */
    private final boolean customBaseUrl;

    AiVendor(String code, String displayName, String defaultBaseUrl, String defaultReasoningKey,
             ReasoningMode defaultReasoningMode, boolean customBaseUrl) {
        this.code = code;
        this.displayName = displayName;
        this.defaultBaseUrl = defaultBaseUrl;
        this.defaultReasoningKey = defaultReasoningKey;
        this.defaultReasoningMode = defaultReasoningMode;
        this.customBaseUrl = customBaseUrl;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDefaultBaseUrl() {
        return defaultBaseUrl;
    }

    public String getDefaultReasoningKey() {
        return defaultReasoningKey;
    }

    public ReasoningMode getDefaultReasoningMode() {
        return defaultReasoningMode;
    }

    public boolean isCustomBaseUrl() {
        return customBaseUrl;
    }

    /**
     * 解析落库值；空值或未知值返回 {@link #CUSTOM}（历史数据与手写配置按自定义兼容处理）。
     */
    public static AiVendor of(String code) {
        if (code == null || code.isBlank()) {
            return CUSTOM;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (AiVendor vendor : values()) {
            if (vendor.code.equals(normalized)) {
                return vendor;
            }
        }
        return CUSTOM;
    }

    /** 是否为合法落库值（含空值按 CUSTOM 处理） */
    public static boolean isValid(String code) {
        if (code == null || code.isBlank()) {
            return true;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (AiVendor vendor : values()) {
            if (vendor.code.equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 思考内容口径。
     */
    public enum ReasoningMode {
        /** 每次返回累计全文（DashScope 等） */
        CUMULATIVE,
        /** 每次返回新增片段 */
        DELTA
    }
}
