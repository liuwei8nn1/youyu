package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.cloud.openfeign.FeignClientBuilder;
import org.springframework.cloud.openfeign.FeignClientProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.LinkedHashMap;

/**
 * 操作日志 - basics 实现自动配置。
 * <p>
 * 引了 {@code youyu-basics-sdk} 的服务自动获得 {@link OperLogPublisher}：
 * 内部 Feign 调用 basics 的 {@code POST /internal/oper-logs} 落库 {@code yy_oper_log}。
 * <p>
 * <b>为什么用 {@link FeignClientBuilder} 而不是 {@code @EnableFeignClients}</b>：
 * 审计是横切能力，每个服务都要用，不应要求每个服务的启动类都改一行
 * （项目里 auth-sdk 为此专门写了「忘记声明」的启动校验）。
 * 编程式构建不依赖组件扫描时机，业务侧只引依赖即可。
 * <p>
 * 业务若自行声明了 {@link OperLogFeignClient}，本自动配置让位。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BasicsOperLogAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(BasicsOperLogAutoConfiguration.class);

    /** Feign 客户端 contextId，同时是 {@code spring.cloud.openfeign.client.config} 下的配置键 */
    private static final String CLIENT_CONTEXT_ID = "operLogFeignClient";

    /**
     * 审计写入的默认连接超时（毫秒）。
     * <p>
     * 发布器在事务 {@code afterCommit} 里同步调用，必须短超时：basics 抖动时
     * 只能拖慢业务几秒，而不是 Feign 默认的 10s / 60s。
     */
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 1_000;

    /** 审计写入的默认读超时（毫秒）。 */
    private static final int DEFAULT_READ_TIMEOUT_MS = 3_000;

    /**
     * 发布器始终注册：客户端装配成功时走 Feign 写入，未装配时降级为只打 WARN，
     * 避免业务服务因为注入了发布器而启动失败。
     */
    @Bean
    @ConditionalOnMissingBean(OperLogPublisher.class)
    public OperLogPublisher operLogPublisher(ObjectProvider<OperLogFeignClient> clientProvider) {
        OperLogFeignClient client = clientProvider.getIfAvailable();
        if (client == null) {
            log.warn("[oper-log] 未装配 OperLogFeignClient，操作日志将不会写入；"
                    + "检查类路径是否有 spring-cloud-starter-openfeign");
        }
        return new OperLogPublisher(client);
    }

    /**
     * Feign 客户端装配（依赖 openfeign，缺失时仅跳过写入客户端，发布器仍降级可用）。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(FeignClientBuilder.class)
    static class OperLogFeignClientConfiguration {

        @Bean
        @ConditionalOnMissingBean(OperLogFeignClient.class)
        public OperLogFeignClient operLogFeignClient(ApplicationContext applicationContext,
                                                     Environment environment,
                                                     ObjectProvider<FeignClientProperties> propertiesProvider) {
            applyDefaultTimeouts(propertiesProvider.getIfAvailable());
            return new FeignClientBuilder(applicationContext)
                    // 第二个参数是服务名（FeignClientBuilder 会同时用作 name 与 contextId 的初值）
                    .forType(OperLogFeignClient.class, OperLogFeignClient.SERVICE_NAME)
                    .contextId(CLIENT_CONTEXT_ID)
                    .url(environment.getProperty(OperLogFeignClient.SERVICE_URL_PROPERTY, ""))
                    .path(OperLogServiceApi.PATH)
                    .build();
        }

        /**
         * 代码里落默认超时，业务侧零配置；需要调整时用标准 Feign 配置覆盖即可：
         * <pre>
         * spring:
         *   cloud:
         *     openfeign:
         *       client:
         *         config:
         *           operLogFeignClient:
         *             connect-timeout: 500
         *             read-timeout: 1500
         * </pre>
         * 只在对应项为空时补，显式配置优先。
         */
        private void applyDefaultTimeouts(@Nullable FeignClientProperties properties) {
            if (properties == null) {
                return;
            }
            if (properties.getConfig() == null) {
                properties.setConfig(new LinkedHashMap<>());
            }
            FeignClientProperties.FeignClientConfiguration clientConfig = properties.getConfig()
                    .computeIfAbsent(CLIENT_CONTEXT_ID, key -> new FeignClientProperties.FeignClientConfiguration());
            if (clientConfig.getConnectTimeout() == null) {
                clientConfig.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT_MS);
            }
            if (clientConfig.getReadTimeout() == null) {
                clientConfig.setReadTimeout(DEFAULT_READ_TIMEOUT_MS);
            }
        }
    }
}
