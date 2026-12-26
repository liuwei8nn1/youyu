package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 模型配置视图（管理端）。
 */
@Data
public class AiModelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;
    /** 模型类型：CHAT / EMBEDDING */
    private String modelType;
    /** 所属提供商主键 */
    private Long providerId;
    /** 所属提供商编码（加载时回填，只读） */
    private String providerCode;
    /** API 实际模型编码 */
    private String modelCode;
    /** 展示名，H5 模型选择器显示 */
    private String displayName;
    /** 是否启用：0-停用，1-启用 */
    private Integer enabled;
    /** 展示排序 */
    private Integer sortOrder;
    /** 自动路由权重 */
    private Integer weight;
    /** 输入单价（分/千 token）；EMBEDDING 模型即向量单价 */
    private Integer inputPricePer1k;
    /** 输出单价（分/千 token）；EMBEDDING 模型不使用 */
    private Integer outputPricePer1k;
    /** 模型级厂商参数 JSON */
    private String vendorParams;
    /** 模型上下文窗口（token） */
    private Integer contextWindowTokens;
    /** 请求保留历史消息条数兜底上限（0 表示不限） */
    private Integer contextMessages;
    /** 单次用户提问内最多模型迭代次数 */
    private Integer maxModelCallsPerRun;
    /** 是否启用摘要压缩：0-否，1-是 */
    private Integer summaryEnabled;
    /** 摘要触发阈值（估算 token） */
    private Integer summaryTriggerTokens;
    /** 摘要保留最近消息条数 */
    private Integer summaryKeepMessages;
    /** 估算 token 的字符/token 比值 */
    private Integer summaryCharsPerToken;
    /** 向量维度（仅 EMBEDDING，固定 1024） */
    private Integer embeddingDimension;
    /** 备注 */
    private String remark;
    /** 配置版本，变更自增 */
    private Long configVersion;
}