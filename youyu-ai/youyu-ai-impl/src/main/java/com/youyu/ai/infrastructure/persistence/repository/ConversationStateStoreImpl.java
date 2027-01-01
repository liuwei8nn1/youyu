package com.youyu.ai.infrastructure.persistence.repository;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.PostgresSaver;
import com.youyu.ai.domain.service.ConversationStateStore;
import com.youyu.ai.infrastructure.external.adapter.agent.SanitizingCheckpointSaver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * 会话 Agent 状态定向清理：按业务 thread_name 删除 {@code graphcheckpoint} / {@code graphthread}。
 * <p>
 * SAA 的 PostgresSaver 没有公开删除 API（release 只把线程置为已释放，行和检查点正文都留着），
 * 所以删除会话时在基础设施层用定向 SQL 清理；检查点表外键带 ON DELETE CASCADE，删线程行即级联删检查点。
 * PostgresSaver 建表语句未给标识符加引号，PostgreSQL 会把表名折成小写 {@code graphthread} / {@code graphcheckpoint}；
 * 只支持 PostgreSQL 存储，配置不到 PostgresSaver 直接抛错，避免悄悄清理错对象。
 */
@Slf4j
@Repository
public class ConversationStateStoreImpl implements ConversationStateStore {

    private static final String DELETE_THREAD_SQL = "DELETE FROM graphthread WHERE thread_name = ?";

    @Resource
    private BaseCheckpointSaver checkpointSaver;

    @Resource
    private ObjectProvider<DataSource> dataSourceProvider;

    @Override
    public void clear(String threadId) {
        // 底层存储必须是 PostgresSaver：Bean 可能被 SanitizingCheckpointSaver 装饰，不能直接用 Bean 判断 instanceof
        BaseCheckpointSaver underlying = SanitizingCheckpointSaver.unwrap(checkpointSaver);
        if (!(underlying instanceof PostgresSaver)) {
            throw new IllegalStateException("AI 会话检查点必须使用 PostgresSaver，当前实现: "
                    + underlying.getClass().getSimpleName());
        }
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource == null) {
            throw new IllegalStateException("未配置 DataSource，无法清理 AI 会话检查点");
        }
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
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
