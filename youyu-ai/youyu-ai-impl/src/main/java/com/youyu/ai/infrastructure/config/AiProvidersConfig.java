package com.youyu.ai.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * AI 提供商配置
 * <p>
 * 从配置文件读取多个 AI 提供商的配置信息
 *
 */
@Data
@Component
@ConfigurationProperties(prefix = "youyu.ai")
public class AiProvidersConfig {
    
    /**
     * 多个 AI 提供商配置
     * key: 提供商名称（如 siliconflow, zhipu, dashscope）
     * value: 提供商配置
     */
    private Map<String, ProviderConfig> providers = new HashMap<>();
    
    @Data
    public static class ProviderConfig {
        /** API Key */
        private String apiKey;
        
        /** Base URL（OpenAI 兼容接口需要）*/
        private String baseUrl;
        
        /** 模型名称 */
        private String model;
        
        /** 类型：历史字段，已不参与客户端选择（所有提供商统一走 OpenAI 兼容协议） */
        private String type = "openai";
    }
}
