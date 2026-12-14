package com.youyu.ai.infrastructure.external.adapter.graph;

import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.CreateOption;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.MysqlSaver;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 检查点存储：优先 MySQL（重启后仍能恢复被中断的会话），初始化失败降级到内存。
 * <p>
 * 为什么不默认内存：人机交互中断后可能隔几分钟甚至隔天才恢复，
 * 进程一重启状态就没了，那 checkpoint 等于白存。降级只应发生在"库连不上"这种异常场景，
 * 此时应用本来就跑不完整，日志里会有明确警告。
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
            log.warn("没有 DataSource，AI 会话检查点存内存（重启后中断的会话无法恢复）");
            return new MemorySaver();
        }
        try {
            return MysqlSaver.builder()
                    .dataSource(dataSource)
                    // MysqlSaver 的默认序列化器是 StateGraph.DEFAULT_JACKSON_SERIALIZER，
                    // 编码不了 state 里的 Spring AI Message，必须与 ConversationGraphFactory 编译图用的保持一致
                    .stateSerializer(new SpringAIStateSerializer())
                    .maxCachedThreads(MAX_CACHED_THREADS)
                    // 首次启动自动建表；表已存在则跳过
                    .createOption(CreateOption.CREATE_IF_NOT_EXISTS)
                    .build();
        } catch (Exception e) {
            log.warn("MySQL 检查点表初始化失败，回退到内存 saver：中断的会话无法恢复，"
                    + "且直到重启前不会重试建表", e);
            return new MemorySaver();
        }
    }
}