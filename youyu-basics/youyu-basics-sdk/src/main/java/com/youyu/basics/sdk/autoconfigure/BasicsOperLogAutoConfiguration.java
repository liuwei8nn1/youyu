package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.operlog.OperLogFeignClient;
import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 操作日志 - basics 实现自动配置。
 * <p>
 * 只做一件事：把 {@link OperLogPublisher} 交给业务（审计是横切能力，每个服务都要用）。
 * <p>
 * <b>发布器只认接口</b>：构造参数是 {@link OperLogServiceApi}，实现由引用方提供——
 * 要么自己 {@code @EnableFeignClients} 声明 {@link OperLogFeignClient}（远程写 basics），
 * 要么提供一个本地实现的 Bean（测试桩 / 本地落库 / 换 MQ）。
 * 本自动配置<b>不注册任何客户端</b>：注册是服务自己的事，SDK 少一层隐式行为。
 * <p>
 * <b>取不到实现也不报错</b>：发布器降级为「只写应用日志」，启动照常。
 * 审计是附加能力，不能把服务启动打断。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BasicsOperLogAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(BasicsOperLogAutoConfiguration.class);

    /**
     * 发布器始终注册。
     * <p>
     * {@code getIfAvailable} 在这里可能抛异常（比如声明了 Feign 客户端但没配
     * {@code service.url.basics-service}，构造时找不到地址），此时同样降级，
     * 不让一个附加能力拖垮启动。
     */
    @Bean
    @ConditionalOnMissingBean(OperLogPublisher.class)
    public OperLogPublisher operLogPublisher(ObjectProvider<OperLogServiceApi> apiProvider) {
        return new OperLogPublisher(resolve(apiProvider));
    }

    private OperLogServiceApi resolve(ObjectProvider<OperLogServiceApi> apiProvider) {
        try {
            OperLogServiceApi api = apiProvider.getIfAvailable();
            if (api == null) {
                log.warn("[oper-log] 未找到 OperLogServiceApi 实现，操作日志只写应用日志、不落库；"
                                + "需要落库请在启动类 @EnableFeignClients 中加入 {} 并配置 {}",
                        OperLogFeignClient.class.getSimpleName(),
                        OperLogFeignClient.SERVICE_URL_PROPERTY);
            }
            return api;
        } catch (BeansException e) {
            log.warn("[oper-log] OperLogServiceApi 装配失败，操作日志只写应用日志、不落库：{}", e.getMessage());
            return null;
        }
    }
}
