package com.youyu.ai.infrastructure.persistence.repository;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.PostgresSaver;
import com.youyu.ai.infrastructure.external.adapter.agent.SanitizingCheckpointSaver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 会话 Agent 状态清理：生产检查点 Bean 被 SanitizingCheckpointSaver 包装后仍须识别底层 PostgresSaver 并真正清理 */
class ConversationStateStoreImplTest {

    private static final String THREAD_ID = "ai-chat/1001/7788";

    @Test
    @DisplayName("生产同型 SanitizingCheckpointSaver(PostgresSaver)：clear 不抛类型异常，执行 release 与线程删除 SQL")
    void clearWorksWhenPostgresSaverWrappedBySanitizer() throws Exception {
        PostgresSaver postgresSaver = mock(PostgresSaver.class);
        BaseCheckpointSaver wrapped = new SanitizingCheckpointSaver(postgresSaver);

        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);

        ConversationStateStoreImpl store = assemble(wrapped, dataSource);
        store.clear(THREAD_ID);

        verify(postgresSaver).release(org.mockito.ArgumentMatchers.any(RunnableConfig.class));
        verify(statement).setString(1, THREAD_ID);
        verify(statement).executeUpdate();
    }

    @Test
    @DisplayName("多层 SanitizingCheckpointSaver 嵌套包装仍能解包识别底层 PostgresSaver")
    void clearWorksWithNestedSanitizerWrapper() throws Exception {
        PostgresSaver postgresSaver = mock(PostgresSaver.class);
        BaseCheckpointSaver wrapped = new SanitizingCheckpointSaver(new SanitizingCheckpointSaver(postgresSaver));

        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);

        ConversationStateStoreImpl store = assemble(wrapped, dataSource);
        store.clear(THREAD_ID);

        verify(statement).executeUpdate();
    }

    @Test
    @DisplayName("非 PostgresSaver 底层存储仍拒绝清理，不执行定向 SQL")
    void clearRejectsNonPostgresUnderlyingSaver() {
        ConversationStateStoreImpl store = assemble(new SanitizingCheckpointSaver(new MemorySaver()), null);

        assertThrows(IllegalStateException.class, () -> store.clear(THREAD_ID));
    }

    private static ConversationStateStoreImpl assemble(BaseCheckpointSaver saver, DataSource dataSource) {
        ConversationStateStoreImpl store = new ConversationStateStoreImpl();
        ReflectionTestUtils.setField(store, "checkpointSaver", saver);
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSource> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(dataSource);
        ReflectionTestUtils.setField(store, "dataSourceProvider", provider);
        return store;
    }
}
