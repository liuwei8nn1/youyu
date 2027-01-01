package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.PostgresSaver;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;

/**
 * 会话 Agent 状态存储：固定使用 PostgreSQL（重启后仍能延续会话上下文，多实例共享检查点）。
 * <p>
 * 必须落库，禁止静默降级到内存：数据源配置缺失或 PostgresSaver 初始化/建表失败时直接启动失败（fail-fast），
 * 避免线上看起来正常、实际会话上下文重启即丢或多副本不一致。
 * 与 ReactAgent 编译时使用的序列化器保持一致（{@link SpringAIStateSerializer}），
 * 否则 state 里的 Spring AI Message 无法编解码。最新检查点缓存由框架默认关闭，
 * 删除会话时定向 SQL 删除线程行（graphthread）即可级联清除检查点。
 */
@Slf4j
@Configuration
public class GraphCheckpointConfig {

    @Bean
    public BaseCheckpointSaver graphCheckpointSaver(
            @Value("${spring.datasource.url}") String jdbcUrl,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password:}") String password) {
        try {
            URI uri = URI.create(jdbcUrl.substring("jdbc:".length()));
            String host = uri.getHost();
            String path = uri.getPath();
            String database = path == null ? "" : path.replaceFirst("^/", "");
            if (host == null || host.isBlank() || database.isBlank()) {
                throw new IllegalArgumentException("无法从 spring.datasource.url 解析 host/database: " + jdbcUrl);
            }
            int port = uri.getPort() > 0 ? uri.getPort() : 5432;
            // SAA 的 PostgresSaver.Builder 只接收 host/port/user/password/database（内部自建 PGSimpleDataSource），
            // 不接受现成 DataSource；首次启动 createTables=true 自动建 graphthread / graphcheckpoint
            BaseCheckpointSaver saver = PostgresSaver.builder()
                    .host(host)
                    .port(port)
                    .user(username)
                    .password(password)
                    .database(database)
                    .stateSerializer(new SpringAIStateSerializer())
                    .createTables(true)
                    .dropTablesFirst(false)
                    .build();
            // 检查点写入边界统一清理待持久化状态副本里的非法工具入参
            return new SanitizingCheckpointSaver(saver);
        } catch (Exception e) {
            log.error("PostgreSQL 检查点表初始化失败，拒绝降级为内存存储", e);
            throw new IllegalStateException("AI 会话检查点 PostgreSQL 存储初始化失败", e);
        }
    }
}
