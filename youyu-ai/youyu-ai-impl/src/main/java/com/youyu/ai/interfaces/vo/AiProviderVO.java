package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 提供商配置视图
 * <p>
 * {@code apiKey} 永不回显：只给 {@code maskedApiKey} 与 {@code hasApiKey}，
 * 前者形如 {@code sk-****abcd}，后者告诉前端「密钥是否已配」。
 */
@Data
public class AiProviderVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 提供商编码 */
    private String providerCode;

    /** 展示名 */
    private String displayName;

    /** OpenAI 兼容接口地址 */
    private String baseUrl;

    /** 默认模型 */
    private String model;

    /** 厂商标识 */
    private String vendor;

    /** 厂商展示名 */
    private String vendorDisplayName;

    /** 厂商级参数 JSON */
    private String vendorParams;

    /** 展示排序 */
    private Integer sortOrder;

    /** 自动路由权重 */
    private Integer weight;

    /** 密钥掩码，形如 sk-****abcd */
    private String maskedApiKey;

    /** 是否已配置密钥 */
    private Boolean hasApiKey;

    /** 是否启用：0-停用，1-启用 */
    private Integer enabled;

    /** 是否默认：0-否，1-是 */
    private Integer isDefault;

    /** 单次调用超时（毫秒） */
    private Integer timeoutMs;

    /** 最大重试次数 */
    private Integer maxRetries;

    /** 输入单价（分/千 token） */
    private Integer inputPricePer1k;

    /** 输出单价（分/千 token） */
    private Integer outputPricePer1k;

    /** 连通性状态：OK / FAIL / UNKNOWN */
    private String healthStatus;

    /** 最近一次连通性测试时间 */
    private LocalDateTime lastCheckTime;

    /** 配置版本 */
    private Long configVersion;

    /** 备注 */
    private String remark;
}
