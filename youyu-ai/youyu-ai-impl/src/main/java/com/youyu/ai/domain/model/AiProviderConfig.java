package com.youyu.ai.domain.model;

import com.youyu.ai.api.constant.AiVendor;
import io.lettuce.core.failover.health.HealthStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * AI 提供商实例（领域模型）。
 * <p>
 * 事实源是 {@code yy_ai_provider_config}，api_key 在库里是密文，
 * 本模型拿到的是解密后的明文，只在内存中使用，禁止写日志；对外回显只能用 {@link #maskedApiKey()}。
 * <p>
 * {@code configVersion} 是缓存失效的唯一依据：任何影响客户端构建的字段变更都要 +1，
 * 注册表只重建版本号变化的 provider。
 */
@Getter
public class AiProviderConfig {

	/**
	 * -- SETTER --
	 *  回填主键（持久化层用）。
	 */
    /** 默认自动路由权重 */
    public static final int DEFAULT_WEIGHT = 100;
    /** 空厂商参数 */
    public static final String DEFAULT_VENDOR_PARAMS = "{}";

	@Setter
	private Long id;
    /** 提供商编码（唯一，如 dashscope / siliconflow） */
    private String providerCode;
    /** 展示名 */
    private String displayName;
    /** OpenAI 兼容接口 baseUrl（含 /v1） */
    private String baseUrl;
    /** 默认模型编码（场景/模型未覆盖时使用） */
    private String model;
    /** 厂商标识，见 {@link AiVendor}；创建后不可修改 */
    private String vendor;
    /** 厂商级参数 JSON 字符串（思考字段、流式 usage、厂商特有参数），解析为 {@code VendorParams} */
    private String vendorParams;
    /** 展示排序，升序，0 表示未设置 */
    private int sortOrder;
    /** 自动路由权重 0-100，0 表示不参与自动路由（当前仅存储） */
    private int weight;
    /** 解密后的 API Key，只在内存使用，禁止写日志 */
    private String apiKey;
    /** 是否启用 */
    private boolean enabled;
    /** 是否为默认提供商（场景未指定时兜底） */
    private boolean defaultProvider;
    /** 请求超时（毫秒） */
    private int timeoutMs;
    /** 失败重试次数 */
    private int maxRetries;
    /** 输入单价（分/千 token） */
    private int inputPricePer1k;
    /** 输出单价（分/千 token） */
    private int outputPricePer1k;
    /** 健康状态：UNKNOWN / OK / FAIL */
    private String healthStatus;
    /** 最近一次健康检查时间 */
    private LocalDateTime lastCheckTime;
    /** 配置版本，变更自增，驱动客户端缓存失效 */
    private long configVersion;
    /** 备注 */
    private String remark;

    private AiProviderConfig() {
    }

    public static AiProviderConfig create(String providerCode, String displayName, String baseUrl, String model,
                                          String apiKey, boolean enabled, boolean defaultProvider, int timeoutMs,
                                          int maxRetries, int inputPricePer1k, int outputPricePer1k,
                                          long configVersion) {
        return create(providerCode, displayName, baseUrl, model, apiKey, enabled, defaultProvider, timeoutMs, maxRetries,
                inputPricePer1k, outputPricePer1k, null, configVersion);
    }
    public static AiProviderConfig create(String providerCode, String displayName, String baseUrl, String model,
                                          String apiKey, boolean enabled, boolean defaultProvider, int timeoutMs,
                                          int maxRetries, int inputPricePer1k, int outputPricePer1k,
                                          String remark) {
        return create(providerCode, displayName, baseUrl, model, apiKey, enabled, defaultProvider, timeoutMs, maxRetries,
                inputPricePer1k, outputPricePer1k, remark, 1L);
    }

    /**
     * 新建提供商：版本从 1 开始，健康状态未知。
     */
    public static AiProviderConfig create(String providerCode, String displayName, String baseUrl, String model,
                                          String apiKey, boolean enabled, boolean defaultProvider, int timeoutMs,
                                          int maxRetries, int inputPricePer1k, int outputPricePer1k, String remark,
                                          long configVersion) {
        return create(providerCode, displayName, baseUrl, model, apiKey, enabled, defaultProvider, timeoutMs,
                maxRetries, inputPricePer1k, outputPricePer1k, remark, configVersion,
                AiVendor.CUSTOM.getCode(), 0, DEFAULT_WEIGHT, DEFAULT_VENDOR_PARAMS);
    }

    /**
     * 新建提供商（完整版）：版本从 1 开始，健康状态未知。
     */
    public static AiProviderConfig create(String providerCode, String displayName, String baseUrl, String model,
                                          String apiKey, boolean enabled, boolean defaultProvider, int timeoutMs,
                                          int maxRetries, int inputPricePer1k, int outputPricePer1k, String remark,
                                          long configVersion, String vendor, int sortOrder, int weight,
                                          String vendorParams) {
        AiProviderConfig config = new AiProviderConfig();
        config.providerCode = providerCode;
        config.displayName = displayName;
        config.baseUrl = baseUrl;
        config.model = model;
        config.vendor = AiVendor.of(vendor).getCode();
        config.vendorParams = normalizeVendorParams(vendorParams);
        config.sortOrder = sortOrder;
        config.weight = weight;
        config.apiKey = apiKey;
        config.enabled = enabled;
        config.defaultProvider = defaultProvider;
        config.timeoutMs = timeoutMs;
        config.maxRetries = maxRetries;
        config.inputPricePer1k = inputPricePer1k;
        config.outputPricePer1k = outputPricePer1k;
        config.healthStatus = HealthStatus.UNKNOWN;
        config.configVersion = configVersion;
        config.remark = remark;
        return config;
    }

	/**
     * 管理端编辑：{@code apiKey} 为 {@code null} 或空白表示不改密钥（页面不回显明文，留空即保持原值）。
     * <p>
     * 只要密钥、接口地址或默认模型发生变化，旧的连通性结论就作废，统一重置为 UNKNOWN 并清空检测时间；
     * 任何字段变更都把 {@code configVersion} +1，让注册表知道要重建客户端。
     */
    public void updateInfo(String displayName, String baseUrl, String model, String apiKey, boolean enabled,
                           int timeoutMs, int maxRetries, int inputPricePer1k, int outputPricePer1k,
                           String remark) {
        updateInfo(displayName, baseUrl, model, apiKey, enabled, timeoutMs, maxRetries, inputPricePer1k,
                outputPricePer1k, remark, this.sortOrder, this.weight, this.vendorParams);
    }

    /**
     * 管理端编辑（完整版）：厂商不可改；排序、权重、厂商参数可改并递增版本。
     */
    public void updateInfo(String displayName, String baseUrl, String model, String apiKey, boolean enabled,
                           int timeoutMs, int maxRetries, int inputPricePer1k, int outputPricePer1k,
                           String remark, int sortOrder, int weight, String vendorParams) {
        boolean connectionChanged = !Objects.equals(this.baseUrl, baseUrl) || !Objects.equals(this.model, model)
                || !Objects.equals(this.vendorParams, normalizeVendorParams(vendorParams));
        if (apiKey != null && !apiKey.isBlank() && !apiKey.equals(this.apiKey)) {
            this.apiKey = apiKey;
            connectionChanged = true;
        }
        this.displayName = displayName;
        this.baseUrl = baseUrl;
        this.model = model;
        if (connectionChanged) {
            this.healthStatus = HealthStatus.UNKNOWN;
            this.lastCheckTime = null;
        }
        this.enabled = enabled;
        this.timeoutMs = timeoutMs;
        this.maxRetries = maxRetries;
        this.inputPricePer1k = inputPricePer1k;
        this.outputPricePer1k = outputPricePer1k;
        this.remark = remark;
        this.sortOrder = sortOrder;
        this.weight = weight;
        this.vendorParams = normalizeVendorParams(vendorParams);
        this.configVersion++;
    }

    /** 厂商参数空值统一落成空对象，避免库里出现 null 字符串 */
    public static String normalizeVendorParams(String vendorParams) {
        return vendorParams == null || vendorParams.isBlank() ? DEFAULT_VENDOR_PARAMS : vendorParams.trim();
    }

    /**
     * 设为 / 取消默认提供商。默认标记进注册表的兜底逻辑，客户端本身不变，
     * 但同样 +1 版本：变更统一走一条刷新路径，避免「只有客户端重建才刷新」的二套逻辑。
     */
    public void changeDefault(boolean defaultProvider) {
        if (this.defaultProvider == defaultProvider) {
            return;
        }
        this.defaultProvider = defaultProvider;
        this.configVersion++;
    }

    /**
     * 记录一次连通性测试结果（纯展示信息，不影响客户端构建，不动 {@code configVersion}）。
     */
    public void markHealth(String healthStatus, LocalDateTime checkTime) {
        this.healthStatus = healthStatus;
        this.lastCheckTime = checkTime;
    }

    /**
     * 还原纯展示类状态（健康结论与备注）。这些字段不参与客户端构建，因此不进 {@link #create} 的入参。
     */
    public void restoreState(String healthStatus, LocalDateTime lastCheckTime, String remark) {
        this.healthStatus = healthStatus;
        this.lastCheckTime = lastCheckTime;
        this.remark = remark;
    }

    /**
     * 能否用于真实调用：启用且配了 key。
     * <p>
     * 没有 key 的 provider 不允许进注册表 —— 否则调用时才发现，错误会落在用户请求上。
     */
    public boolean usable() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }

    /**
     * 掩码展示：{@code sk-****abcd}，只用于接口回显，任何地方都不得回显明文。
     */
    public String maskedApiKey() {
        if (apiKey == null || apiKey.isBlank()) {
            return "";
        }
        if (apiKey.length() <= 12) {
            return "****";
        }
        return apiKey.substring(0, 3) + "****" + apiKey.substring(apiKey.length() - 4);
    }

    /**
     * 连通性状态取值（与 {@code yy_ai_provider_config.health_status} 列一致）。
     */
    public static final class HealthStatus {

        public static final String OK = "OK";
        public static final String FAIL = "FAIL";
        public static final String UNKNOWN = "UNKNOWN";

        private HealthStatus() {
        }
    }
}
