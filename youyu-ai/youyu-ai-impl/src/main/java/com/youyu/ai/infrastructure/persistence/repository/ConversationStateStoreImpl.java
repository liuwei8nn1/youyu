package com.youyu.ai.infrastructure.persistence.repository;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.youyu.ai.domain.service.ConversationStateStore;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * 会话 Agent 状态定向清理：按业务 thread_name 删除 {@code GRAPH_CHECKPOINT} / {@code GRAPH_THREAD}。
 * <p>
 * SAA 的 MysqlSaver 没有公开删除 API（release 只把线程置为已释放，行和检查点正文都留着），
 * 所以删除会话时在基础设施层用定向 SQL 清理；检查点表外键带 ON DELETE CASCADE，删线程行即级联删检查点。
 * 内存 saver（无 DataSource）走 release 直接移除线程。
 */
@Slf4j
@Repository
public class ConversationStateStoreImpl implements ConversationStateStore {

    private static final String DELETE_THREAD_SQL = "DELETE FROM GRAPH_THREAD WHERE thread_name = ?";

    @Resource
    private BaseCheckpointSaver checkpointSaver;

    @Resource
    private ObjectProvider<DataSource> dataSourceProvider;

    @Override
    public void clear(String threadId) {
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource == null) {
            try {
                checkpointSaver.release(config);
            } catch (Exception e) {
                throw new IllegalStateException("清理 AI 会话内存状态失败: " + threadId, e);
            }
            return;
        }
        // 先软释放：清掉 latest-checkpoint 缓存（若开启）；失败不影响后面的定向删除
        try {
            checkpointSaver.release(config);
        } catch (Exception e) {
            log.warn("释放 AI 会话检查点失败: threadId={}", threadId, e);
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(DELETE_THREAD_SQL)) {
            statement.setString(1, threadId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("删除 AI 会话检查点失败: " + threadId, e);
        }
    }
}