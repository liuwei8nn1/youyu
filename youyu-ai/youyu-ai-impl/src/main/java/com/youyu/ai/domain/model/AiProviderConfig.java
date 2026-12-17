package com.youyu.ai.domain.model;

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
	@Setter
	private Long id;
    private String providerCode;
    private String displayName;
    private String baseUrl;
    private String model;
    private String apiKey;
    private boolean enabled;
    private boolean defaultProvider;
    private int timeoutMs;
    private int maxRetries;
    private int inputPricePer1k;
    private int outputPricePer1k;
    private String healthStatus;
    private LocalDateTime lastCheckTime;
    private long configVersion;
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
        AiProviderConfig config = new AiProviderConfig();
        config.providerCode = providerCode;
        config.displayName = displayName;
        config.baseUrl = baseUrl;
        config.model = model;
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
        boolean connectionChanged = !Objects.equals(this.baseUrl, baseUrl) || !Objects.equals(this.model, model);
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
        this.configVersion++;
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
