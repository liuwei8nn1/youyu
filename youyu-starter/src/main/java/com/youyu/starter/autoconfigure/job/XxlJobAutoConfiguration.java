package com.youyu.starter.autoconfigure.job;

import com.youyu.framework.security.encrypt.field.batch.CryptoBatchService;
import com.xxl.job.core.executor.impl.XxlJobSpringExecutor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * xxl-job 自动配置
 * <p>
 * 只有 {@code xxl.job.enabled=true} 时才装配，默认关闭——本地不启动 xxl-job 不影响应用启动，
 * 也不会尝试连接调度中心。启用后由 xxl-job 调度中心触发 {@link CryptoBatchJobHandler} 执行字段加密跑批。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(XxlJobSpringExecutor.class)
@ConditionalOnProperty(prefix = "xxl.job", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(XxlJobProperties.class)
public class XxlJobAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public XxlJobSpringExecutor xxlJobExecutor(XxlJobProperties properties) {
        XxlJobProperties.Admin admin = properties.getAdmin();
        XxlJobProperties.Executor executor = properties.getExecutor();
        XxlJobSpringExecutor bean = new XxlJobSpringExecutor();
        bean.setAdminAddresses(admin.getAddresses());
        bean.setAppname(executor.getAppname());
        bean.setAddress(executor.getAddress());
        bean.setIp(executor.getIp());
        bean.setPort(executor.getPort());
        bean.setAccessToken(properties.getAccessToken());
        bean.setLogPath(executor.getLogpath());
        bean.setLogRetentionDays(executor.getLogretentiondays());
        return bean;
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(CryptoBatchService.class)
    public CryptoBatchJobHandler cryptoBatchJobHandler(CryptoBatchService cryptoBatchService) {
        return new CryptoBatchJobHandler(cryptoBatchService);
    }
}
