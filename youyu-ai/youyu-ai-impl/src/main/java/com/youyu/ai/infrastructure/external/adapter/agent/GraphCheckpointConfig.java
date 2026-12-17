package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.CreateOption;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.MysqlSaver;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 会话 Agent 状态存储：固定使用 MySQL（重启后仍能延续会话上下文，多实例共享检查点）。
 * <p>
 * 必须落库，禁止静默降级到内存：没有 DataSource 或 MysqlSaver 初始化/建表失败时直接启动失败（fail-fast），
 * 避免线上看起来正常、实际会话上下文重启即丢或多副本不一致。
 * 与 ReactAgent 编译时使用的序列化器保持一致（{@link SpringAIStateSerializer}），
 * 否则 state 里的 Spring AI Message 无法编解码。latest-checkpoint 缓存不启用（框架默认关闭），
 * 删除会话时定向 SQL 删除线程行即可清除状态。
 */
@Slf4j
@Configuration
public class GraphCheckpointConfig {

    /** 最多缓存多少个会话的最新检查点；量级按"同时活跃会话"估 */
    private static final int MAX_CACHED_THREADS = 256;

    @Bean
    public BaseCheckpointSaver graphCheckpointSaver(ObjectProvider<DataSource> dataSourceProvider) {
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource == null) {
            throw new IllegalStateException("未配置 DataSource，AI 会话检查点必须使用 MySQL 存储");
        }
        try {
            return MysqlSaver.builder()
                    .dataSource(dataSource)
                    .stateSerializer(new SpringAIStateSerializer())
                    .maxCachedThreads(MAX_CACHED_THREADS)
                    // 首次启动自动建表；表已存在则跳过
                    .createOption(CreateOption.CREATE_IF_NOT_EXISTS)
                    .build();
        } catch (Exception e) {
            log.error("MySQL 检查点表初始化失败，拒绝降级为内存存储", e);
            throw new IllegalStateException("AI 会话检查点 MySQL 存储初始化失败", e);
        }
    }
}