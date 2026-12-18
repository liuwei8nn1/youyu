package com.youyu.starter.autoconfigure.mq;

import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.youyu.framework.datasource.mybatis.DynamicTableNameRegistry;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.framework.mq.enhancer.DeadLetterService;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterAdminService;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterReplayService;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterRepository;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterServiceImpl;
import com.youyu.framework.mq.enhancer.dlq.MybatisDeadLetterRepository;
import com.youyu.framework.mq.enhancer.dlq.persistence.entity.DeadLetterDO;
import com.youyu.framework.mq.enhancer.dlq.persistence.mapper.DeadLetterMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * 死信队列（DLQ）自动配置
 * <p>
 * 职责：把消费最终失败（重试耗尽）的消息持久化到 PostgreSQL 表 {@code yy_mq_dead_letter}。
 * <p>
 * 与 {@link MqCompensationAutoConfiguration} 同一套装配思路：
 * <ul>
 *   <li>{@link MybatisDeadLetterRepository} / {@link DeadLetterServiceImpl} 等实现类
 *       不带 {@code @Component/@Service}，由本配置显式 {@code @Bean} 注册，
 *       业务应用扫描基包（如 {@code com.youyu.order}）不会覆盖到 {@code com.youyu.framework}，
 *       靠自动装配而不是组件扫描暴露 Bean 才是可靠路径。</li>
 *   <li>业务方已定义的 Bean 优先（{@code @ConditionalOnMissingBean}），可逐项替换。</li>
 * </ul>
 * <p>
 * 依赖 {@link SqlSessionFactory}（集成方提供了 DataSource 且 MyBatis-Plus 已装配，库里已建死信表），
 * 有 MQ 但无数据源的服务（如网关）不会装配任何死信能力，
 * {@code RetryEnhancer} 会降级为仅打 WARN 日志。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass({YouYuMqProperties.class, SqlSessionFactory.class})
@ConditionalOnProperty(name = "youyu.mq.enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(YouYuMqProperties.class)
@AutoConfigureAfter({
        YouYuMqAutoConfiguration.class,
        com.youyu.starter.autoconfigure.data.DataAutoConfiguration.class,
        MybatisPlusAutoConfiguration.class
})
public class DlqAutoConfiguration {

    /** 死信表 Mapper（框架的 Mapper 不在业务服务的 @MapperScan 扫描范围内，用 MapperFactoryBean 显式注册） */
    @Bean
    @ConditionalOnMissingBean(DeadLetterMapper.class)
    public MapperFactoryBean<DeadLetterMapper> deadLetterMapper(SqlSessionFactory sqlSessionFactory) {
        MapperFactoryBean<DeadLetterMapper> factoryBean = new MapperFactoryBean<>(DeadLetterMapper.class);
        factoryBean.setSqlSessionFactory(sqlSessionFactory);
        return factoryBean;
    }

    /**
     * 死信仓储 MyBatis-Plus 实现（表名来自 youyu.mq.dlq.table-name，默认 yy_mq_dead_letter，
     * 配置值注册进动态表名映射时做白名单校验）
     */
    @Bean
    @ConditionalOnMissingBean(DeadLetterRepository.class)
    public MybatisDeadLetterRepository deadLetterRepository(DeadLetterMapper deadLetterMapper,
                                                            YouYuMqProperties properties,
                                                            DynamicTableNameRegistry tableNameRegistry) {
        tableNameRegistry.register(DeadLetterDO.TABLE_NAME, properties.getDlq().getTableName());
        return new MybatisDeadLetterRepository(deadLetterMapper);
    }

    /** 死信服务（重试耗尽后写入死信表） */
    @Bean
    @ConditionalOnMissingBean(DeadLetterService.class)
    public DeadLetterService deadLetterService(DeadLetterRepository repository,
                                               ObjectProvider<JsonMapper> objectMapperProvider,
                                               YouYuMqProperties properties,
                                               Environment environment) {
        return new DeadLetterServiceImpl(repository, resolveObjectMapper(objectMapperProvider), properties,
                environment.getProperty("spring.application.name", "unknown"));
    }

    /** 死信运维服务（分页查询 / 重放 / 忽略 / 删除 / 统计） */
    @Bean
    @ConditionalOnMissingBean(DeadLetterAdminService.class)
    public DeadLetterAdminService deadLetterAdminService(DeadLetterRepository repository,
                                                         DeadLetterReplayService replayService,
                                                         Environment environment) {
        return new DeadLetterAdminService(repository, replayService,
                environment.getProperty("spring.application.name", "unknown"));
    }

    /** 死信重放服务（把死信重新投回原 topic） */
    @Bean
    @ConditionalOnMissingBean(DeadLetterReplayService.class)
    public DeadLetterReplayService deadLetterReplayService(DeadLetterRepository repository,
                                                           ObjectProvider<YouYuMqTemplate> mqTemplateProvider,
                                                           Environment environment) {
        return new DeadLetterReplayService(repository, mqTemplateProvider,
                environment.getProperty("spring.application.name", "unknown"));
    }

    private JsonMapper resolveObjectMapper(ObjectProvider<JsonMapper> provider) {
        JsonMapper mapper = provider.getIfAvailable();
        if (mapper == null) {
            mapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();
        }
        return mapper;
    }
}