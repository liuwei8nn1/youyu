package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.basics.api.operlog.OperLogFeignConfiguration;
import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.model.Result;
import feign.Request;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * {@link BasicsOperLogAutoConfiguration} 的装配测试。
 * <p>
 * 钉住三件事：
 * <ol>
 *   <li>只引 SDK 就有 {@link OperLogPublisher}，<b>但不会</b>替业务注册 Feign 客户端；</li>
 *   <li>没有任何 {@link OperLogServiceApi} 实现时降级，启动不失败、publish 不抛异常；</li>
 *   <li>业务提供实现时发布器就走它（Feign / 本地实现 / 测试桩一视同仁）。</li>
 * </ol>
 */
class BasicsOperLogAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(BasicsOperLogAutoConfiguration.class));

    @Test
    @DisplayName("只注册发布器，不替业务注册 Feign 客户端")
    void registersOnlyPublisher() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(OperLogPublisher.class);
            // 客户端由业务在 @EnableFeignClients 里自己声明，SDK 不插手
            assertThat(context.getBeansOfType(OperLogFeignClient.class)).isEmpty();
        });
    }

    @Test
    @DisplayName("没有任何实现时降级：启动不失败，publish 只留日志")
    void degradesWithoutImplementation() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();

            OperLogPublisher publisher = context.getBean(OperLogPublisher.class);
            assertThatCode(() -> publisher.publish(OperLogMessage.builder()
                    .module("test")
                    .operation("无实现时写入")
                    .build()))
                    .doesNotThrowAnyException();
        });
    }

    @Test
    @DisplayName("业务提供 OperLogServiceApi 实现时，发布器走业务实现")
    void customImplementationWins() {
        AtomicBoolean called = new AtomicBoolean();
        runner.withBean(OperLogServiceApi.class, () -> message -> {
                    called.set(true);
                    return Result.success(true);
                })
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    context.getBean(OperLogPublisher.class)
                            .publish(OperLogMessage.builder().module("test").operation("自定义实现").build());
                    assertThat(called).isTrue();
                });
    }

    @Test
    @DisplayName("Feign 客户端自带 1s / 3s 超时，避免审计写入挂住业务线程")
    void feignClientShipsShortTimeouts() {
        Request.Options options = new OperLogFeignConfiguration().operLogRequestOptions();

        assertThat(options.connectTimeoutMillis()).isEqualTo(1000);
        assertThat(options.readTimeoutMillis()).isEqualTo(3000);
    }
}
