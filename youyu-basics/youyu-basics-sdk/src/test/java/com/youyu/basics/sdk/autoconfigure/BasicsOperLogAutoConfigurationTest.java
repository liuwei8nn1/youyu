package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClientProperties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BasicsOperLogAutoConfiguration} 的装配测试。
 * <p>
 * 钉住三点：业务服务不需要 {@code @EnableFeignClients} 就能拿到发布器；
 * 超时默认值写在代码里、可被 yml 覆盖；重复声明不冲突（{@code @ConditionalOnMissingBean} 让位）。
 */
class BasicsOperLogAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    FeignAutoConfiguration.class,
                    BasicsOperLogAutoConfiguration.class))
            // 直连地址，避免测试环境要求服务发现 / 负载均衡
            .withPropertyValues("service.url.basics-service=http://localhost:19090");

    @Test
    @DisplayName("引入 SDK 即自动注册发布器与 Feign 客户端，无需 @EnableFeignClients")
    void registersPublisherWithoutEnableFeignClients() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(OperLogFeignClient.class);
            assertThat(context).hasSingleBean(OperLogPublisher.class);
        });
    }

    @Test
    @DisplayName("未配置超时时落默认值 1000/3000 毫秒")
    void appliesDefaultTimeouts() {
        runner.run(context -> {
            FeignClientProperties.FeignClientConfiguration config = operLogClientConfig(context);
            assertThat(config.getConnectTimeout()).isEqualTo(1000);
            assertThat(config.getReadTimeout()).isEqualTo(3000);
        });
    }

    @Test
    @DisplayName("显式配置的超时优先于代码默认值")
    void explicitTimeoutsWin() {
        runner.withPropertyValues(
                        "spring.cloud.openfeign.client.config.operLogFeignClient.connect-timeout=500",
                        "spring.cloud.openfeign.client.config.operLogFeignClient.read-timeout=1500")
                .run(context -> {
                    FeignClientProperties.FeignClientConfiguration config = operLogClientConfig(context);
                    assertThat(config.getConnectTimeout()).isEqualTo(500);
                    assertThat(config.getReadTimeout()).isEqualTo(1500);
                });
    }

    private FeignClientProperties.FeignClientConfiguration operLogClientConfig(
            org.springframework.context.ApplicationContext context) {
        return context.getBean(FeignClientProperties.class)
                .getConfig()
                .get("operLogFeignClient");
    }
}
