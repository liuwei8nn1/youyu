package com.youyu.starter.autoconfigure.mq;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.datasource.mybatis.DynamicTableNameRegistry;
import com.youyu.framework.mq.compensation.admin.MqCompensationAdminService;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.compensation.infrastructure.persistence.entity.MessageCompensationDO;
import com.youyu.framework.mq.compensation.infrastructure.persistence.mapper.MessageCompensationMapper;
import com.youyu.framework.mq.compensation.infrastructure.persistence.repository.MybatisMessageCompensationRepository;
import com.youyu.framework.mq.compensation.infrastructure.task.MqCompensationTask;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * MQ 补偿机制自动配置
 * <p>
 * 职责：只提供能力 Bean，不提供调用入口：
 * 1. 装配补偿仓储（默认同时实现运维扩展接口 {@code MessageCompensationAdminRepository}）、
 *    补偿应用服务与可靠生产者；
 * 2. 定时重发任务 {@link MqCompensationTask} 默认不装配，需显式
 *    {@code youyu.mq.compensation.schedule.enabled=true} 才开启（同时才引入 {@link EnableScheduling}）；
 *    检测到 {@code xxl.job.enabled=true} 时不装配，让位给调度中心的 {@code mqCompensationJob}。
 *    为什么要显式开：没引入 Redis（无 {@link DistributedLock}）时，多实例各自跑 {@code @Scheduled}
 *    会重复重发；宁可让人主动选一次，也不要“看不见的定时任务”在生产环境默默跑。
 * 3. 不提供任何 HTTP 入口：统计/分页查询/手动重发/重置都是普通 Bean 方法，
 *    需要管理页面时由业务自己写 Controller 包一层（鉴权、菜单、路由权限均属业务职责）；
 * 4. 业务方已定义的 Bean 优先，允许逐项替换（Repository / Producer / 整体关闭）。
 * <p>
 * 装配条件：
 * <ul>
 *   <li>类路径存在 {@code RocketMQTemplate}（网关等不依赖 MQ 的服务不会装配任何东西）</li>
 *   <li>{@code youyu.mq.compensation.enabled=true}（默认 true）</li>
 *   <li>需要 {@link SqlSessionFactory}（即集成方提供了 DataSource 且 MyBatis-Plus 已装配，库里已建补偿表）</li>
 * </ul>
 * <p>
 * 关于 {@code @ConditionalOnBean}：只能出现在自动配置类中（本类满足），且只能用来判断
 * <b>其他自动配置 / 业务配置</b> 提供的 Bean（如 {@link RocketMQTemplate}）；
 * 本类内部 Bean 之间的依赖一律用 {@link ObjectProvider} 在方法体内判空，
 * 不把正确性押在 {@code @Bean} 方法的声明顺序上。
 */
@Configuration(proxyBeanMethods = false)
@Slf4j
@ConditionalOnClass(YouYuMqTemplate.class)
@ConditionalOnProperty(name = "youyu.mq.compensation.enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(MqCompensationProperties.class)
@AutoConfigureAfter({
        com.youyu.starter.autoconfigure.mq.YouYuMqAutoConfiguration.class,
        com.youyu.starter.autoconfigure.data.DataAutoConfiguration.class,
        MybatisPlusAutoConfiguration.class
})
public class MqCompensationAutoConfiguration {

    /**
     * 自动配置默认的补偿表 Mapper
     * <p>
     * 框架的 Mapper 不在业务服务的 {@code @MapperScan} 扫描范围内，用 MapperFactoryBean 显式注册。
     */
    @Bean
    @ConditionalOnMissingBean(MessageCompensationMapper.class)
    public MapperFactoryBean<MessageCompensationMapper> messageCompensationMapper(
            SqlSessionFactory sqlSessionFactory) {
        MapperFactoryBean<MessageCompensationMapper> factoryBean =
                new MapperFactoryBean<>(MessageCompensationMapper.class);
        factoryBean.setSqlSessionFactory(sqlSessionFactory);
        return factoryBean;
    }

    /**
     * 自动配置默认的 Repository 实现（MyBatis-Plus）
     * <p>
     * 注意：
     * 1. 只有在业务方没有自定义 Repository 时才创建
     * 2. 返回具体类型，使 {@code MessageCompensationAdminRepository}（统计/分页查询/重置）
     *    也能按接口类型被业务 Controller 注入；若返回接口类型，就只能注入到主接口
     * 3. 支持通过配置文件自定义表名（注册进动态表名映射，配置值做白名单校验）
     */
    @Bean
    @ConditionalOnMissingBean(MessageCompensationRepository.class)
    public MybatisMessageCompensationRepository messageCompensationRepository(
            MessageCompensationMapper mapper,
            MqCompensationProperties properties,
            DynamicTableNameRegistry tableNameRegistry) {
        tableNameRegistry.register(MessageCompensationDO.TABLE_NAME, properties.getTableName());
        return new MybatisMessageCompensationRepository(mapper);
    }

    /**
     * 补偿运维服务（按 {@code spring.application.name} 隔离）。
     * <p>
     * 只有仓储同时实现运维扩展接口时才装配；业务服务写 Controller 直接注入本 Bean 即可，
     * 不需要自己拼 serviceName，也不会误查到别的服务。
     */
    @Bean
    @ConditionalOnMissingBean(MqCompensationAdminService.class)
    public MqCompensationAdminService mqCompensationAdminService(
            ObjectProvider<MessageCompensationAdminRepository> adminRepositoryProvider,
            Environment environment) {
        MessageCompensationAdminRepository adminRepository = adminRepositoryProvider.getIfAvailable();
        if (adminRepository == null) {
            log.debug("未找到 MessageCompensationAdminRepository，MQ 补偿运维服务不装配");
            return null;
        }
        return new MqCompensationAdminService(adminRepository,
                environment.getProperty("spring.application.name", "unknown"));
    }

    /**
     * 自动配置补偿服务
     * <p>
     * 注意：需要 RocketMQTemplate 存在时才创建
     */
    @Bean
    @ConditionalOnMissingBean(MessageCompensationService.class)
    @ConditionalOnBean(YouYuMqTemplate.class)
    public MessageCompensationService messageCompensationService(
            MessageCompensationRepository repository,
            YouYuMqTemplate youYuMqTemplate,
            MqCompensationProperties properties,
            Environment environment) {
        return new MessageCompensationService(repository, youYuMqTemplate, properties,
                environment.getProperty("spring.application.name", "unknown"));
    }

    /**
     * 装配定时补偿任务（默认关闭，需显式开启）
     * <p>
     * 不用 {@code @ConditionalOnBean(MessageCompensationService.class)}：被条件引用的 Bean
     * 必须在本方法之前已完成定义注册，同类 {@code @Bean} 之间只靠声明顺序保证，太脆弱；
     * 改为运行时从 {@link ObjectProvider} 取，取不到就不装配。
     * <p>
     * 不开启时的替代做法：自己注入 {@link MessageCompensationService#execute()}
     * 交给 XXL-Job 等分布式调度（由调度平台保证单实例执行）。
     * <p>
     * 同时配了 XXL-Job（{@code xxl.job.enabled=true}）时不会装配本任务：
     * 两者都开只会白跑一轮（并由逐条抢占兜底），不如直接让位给调度中心。
     */
    @Bean
    @ConditionalOnMissingBean(MqCompensationTask.class)
    @ConditionalOnProperty(name = "youyu.mq.compensation.schedule.enabled", havingValue = "true")
    @ConditionalOnProperty(prefix = "xxl.job", name = "enabled", havingValue = "false", matchIfMissing = true)
    public MqCompensationTask mqCompensationTask(
            ObjectProvider<MessageCompensationService> serviceProvider,
            MqCompensationProperties properties,
            ObjectProvider<DistributedLock> distributedLockProvider,
            Environment environment) {
        MessageCompensationService compensationService = serviceProvider.getIfUnique();
        if (compensationService == null) {
            // 例如没有 YouYuMqTemplate，补偿服务未装配；返回 null 则本 Bean 不注册，@Scheduled 也不会生效
            log.warn("已开启 youyu.mq.compensation.schedule.enabled，但未找到 MessageCompensationService，"
                    + "定时补偿任务本次不装配，请确认 MQ 与补偿仓储已正常启用");
            return null;
        }

        // 锁 Key 必须带应用名：多个微服务共用同一个 Redis 时不能互相阻塞
        String applicationName = environment.getProperty("spring.application.name", "youyu");
        String lockKey = "yy:mq:compensation:%s:%s".formatted(applicationName, properties.getTableName());
        return new MqCompensationTask(compensationService, properties, distributedLockProvider, lockKey);
    }

    /**
     * 为定时补偿任务开启 Spring 调度能力
     * <p>
     * Spring Boot 不会自动处理 {@code @Scheduled}，必须有 {@link EnableScheduling}。
     * 该开关与内置任务条件完全一致：没开内置任务，就不会给业务引入全局调度能力。
     */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnProperty(name = "youyu.mq.compensation.schedule.enabled", havingValue = "true")
    @ConditionalOnProperty(prefix = "xxl.job", name = "enabled", havingValue = "false", matchIfMissing = true)
    static class MqCompensationSchedulingConfiguration {
    }
}
