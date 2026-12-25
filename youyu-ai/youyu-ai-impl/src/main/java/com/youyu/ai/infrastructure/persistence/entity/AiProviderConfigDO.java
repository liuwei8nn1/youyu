package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.common.crypto.EncryptedField;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * AI 提供商配置持久化对象。
 * <p>
 * api_key 用影子字段方案落库：{@link #apiKey} 是明文（{@code exist = false}，不落库），
 * 由 {@code EncryptedFieldInterceptor} 加解密到 {@link #apiKeyCipher}。
 * 业务与日志只能碰明文或 {@code AiProviderConfig#maskedApiKey()}，密文字段由框架维护。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_provider_config")
public class AiProviderConfigDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 提供商编码，如 dashscope / siliconflow */
    private String providerCode;

    /** 展示名 */
    private String displayName;

    /** OpenAI 兼容接口地址 */
    private String baseUrl;

    /** 默认模型 */
    private String model;

    /** 厂商标识，见 {@code AiVendor}；创建后不可改 */
    private String vendor;

    /** 厂商级参数 JSON 字符串 */
    private String vendorParams;

    /** 展示排序，升序，0 表示未设置 */
    private Integer sortOrder;

    /** 自动路由权重 0-100，0 表示不参与自动路由 */
    private Integer weight;

    /** API Key 明文（不落库，框架加解密时读写） */
    @TableField(exist = false)
    @EncryptedField(context = AiProviderConfigDO.API_KEY_CONTEXT,
            deterministic = false,
            cipherField = AiProviderConfigDO.API_KEY_CIPHER_FIELD)
    private String apiKey;

    /** API Key 密文，落库 api_key_cipher 列，框架维护勿直接读 */
    @TableField(AiProviderConfigDO.API_KEY_CIPHER)
    private String apiKeyCipher;

    /** 是否启用：0-停用，1-启用 */
    private Integer enabled;

    /** 是否默认：0-否，1-是 */
    @TableField("is_default")
    private Integer isDefault;

    /** 单次调用超时（毫秒） */
    private Integer timeoutMs;

    /** 最大重试次数 */
    private Integer maxRetries;

    /** 输入单价（分/千 token） */
    @TableField(INPUT_PRICE_PER_1K)
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token） */
    @TableField(OUTPUT_PRICE_PER_1K)
    private Integer outputPricePer1k;

    /** 连通性状态：OK / FAIL / UNKNOWN */
    private String healthStatus;

    /** 最近一次连通性测试时间；显式写回 null（换 key/baseUrl/model 时清空旧检测时间） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime lastCheckTime;

    /** 配置版本，变更自增，驱动缓存失效 */
    private Long configVersion;

    /** 备注 */
    private String remark;

    /** API Key 的加密上下文，密钥派生参数，永久不可修改 */
    public static final String API_KEY_CONTEXT = "ai.provider.api_key";

    /** API Key 密文字段名，与 {@code @EncryptedField#cipherField} 保持一致 */
    public static final String API_KEY_CIPHER_FIELD = "apiKeyCipher";

    // ==================== 字段常量 ====================
    public static final String PROVIDER_CODE = "provider_code";
    public static final String DISPLAY_NAME = "display_name";
    public static final String BASE_URL = "base_url";
    public static final String MODEL = "model";
    public static final String VENDOR = "vendor";
    public static final String VENDOR_PARAMS = "vendor_params";
    public static final String SORT_ORDER = "sort_order";
    public static final String WEIGHT = "weight";
    public static final String API_KEY_CIPHER = "api_key_cipher";
    public static final String ENABLED = "enabled";
    public static final String IS_DEFAULT = "is_default";
    public static final String TIMEOUT_MS = "timeout_ms";
    public static final String MAX_RETRIES = "max_retries";
    public static final String INPUT_PRICE_PER_1K = "input_price_per_1k";
    public static final String OUTPUT_PRICE_PER_1K = "output_price_per_1k";
    public static final String HEALTH_STATUS = "health_status";
    public static final String LAST_CHECK_TIME = "last_check_time";
    public static final String CONFIG_VERSION = "config_version";
}
