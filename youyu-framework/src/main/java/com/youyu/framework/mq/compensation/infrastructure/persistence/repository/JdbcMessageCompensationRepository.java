package com.youyu.framework.mq.compensation.infrastructure.persistence.repository;

import com.youyu.framework.mq.compensation.domain.model.CompensationStats;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * MQ 消息补偿仓储 JDBC 实现
 * <p>
 * 职责：
 * 1. 基于 JdbcTemplate 实现数据访问，不依赖 MyBatis-Plus
 * 2. 支持自定义表名
 * 3. 降低集成方的依赖负担
 * <p>
 * 同时实现运维扩展接口 {@link MessageCompensationAdminRepository}，
 * 为业务自己封装的运维功能提供统计与人工重置能力。
 */
public class JdbcMessageCompensationRepository implements MessageCompensationRepository,
        MessageCompensationAdminRepository {

    private final JdbcTemplate jdbcTemplate;
    private final String tableName;

    /** 表名会直接拼接进 SQL，只允许合法标识符字符 */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    private static final RowMapper<MessageCompensationRecord> ROW_MAPPER = new MessageCompensationRecordRowMapper();

    public JdbcMessageCompensationRepository(JdbcTemplate jdbcTemplate, String tableName) {
        // 配置写错时启动即失败，而不是把非法字符串带进 SQL
        if (tableName == null || !TABLE_NAME_PATTERN.matcher(tableName).matches()) {
            throw new IllegalArgumentException(
                "非法的 MQ 补偿表名：" + tableName + "，只允许字母、数字与下划线（它会直接拼接进 SQL）");
        }
        this.jdbcTemplate = jdbcTemplate;
        this.tableName = tableName;
    }

    @Override
    public void save(MessageCompensationRecord record) {
        String sql = "INSERT INTO " + tableName +
            " (message_id, topic, tag, message_key, message_body, retry_count, max_retry_count, " +
            "status, delay_millis, error_message, next_retry_time, create_time, update_time) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        jdbcTemplate.update(sql,
            record.getMessageId(),
            record.getTopic(),
            record.getTag(),
            record.getMessageKey(),
            record.getMessageBody(),
            record.getRetryCount(),
            record.getMaxRetryCount(),
            record.getStatus(),
            record.getDelayMillis() != null ? record.getDelayMillis() : 0L,
            record.getErrorMessage(),
            record.getNextRetryTime(),
            record.getCreateTime(),
            record.getUpdateTime()
        );
    }

    @Override
    public void update(MessageCompensationRecord record) {
        String sql = "UPDATE " + tableName + 
            " SET status = ?, error_message = ?, retry_count = ?, " +
            "next_retry_time = ?, update_time = ? WHERE id = ?";
        
        jdbcTemplate.update(sql,
            record.getStatus(),
            record.getErrorMessage(),
            record.getRetryCount(),
            record.getNextRetryTime(),
            record.getUpdateTime(),
            record.getId()
        );
    }

    /**
     * 乐观抢占：单条带状态条件的 UPDATE，影响行数为 1 才算抢到
     * <p>
     * 分布式锁的租约到期后其他实例可能进入同一批扫描，本方法是防止同一条消息被重发两次的最后一道屏障。
     */
    @Override
    public boolean markAsProcessing(Long id, int expectedStatus) {
        String sql = "UPDATE " + tableName +
            " SET status = ?, update_time = ? WHERE id = ? AND status = ?";

        return jdbcTemplate.update(sql,
            MessageCompensationRecord.STATUS_PROCESSING,
            LocalDateTime.now(),
            id,
            expectedStatus
        ) > 0;
    }

    /**
     * 单参数版本：不做"处理中"超时回收
     */
    @Override
    public List<MessageCompensationRecord> findPendingCompensations(int limit) {
        return findPendingCompensations(limit, null);
    }

    /**
     * 查询待补偿记录（含崩溃回收）
     * <p>
     * 两类记录会被取到：
     * 1. status=0 且 next_retry_time 已到点（或为空）
     * 2. status=1 但 update_time 早于截止时间的——上一轮补偿任务拉到后未写完状态
     *    （进程重启/崩溃），不回收就会永久卡在"处理中"
     */
    @Override
    public List<MessageCompensationRecord> findPendingCompensations(int limit, Duration processingTimeout) {
        LocalDateTime now = LocalDateTime.now();

        if (processingTimeout == null || processingTimeout.isZero() || processingTimeout.isNegative()) {
            String sql = "SELECT * FROM " + tableName +
                " WHERE status = ? AND (next_retry_time IS NULL OR next_retry_time <= ?) " +
                "ORDER BY create_time LIMIT ?";

            return jdbcTemplate.query(sql, ROW_MAPPER,
                MessageCompensationRecord.STATUS_PENDING,
                now,
                limit
            );
        }

        LocalDateTime processingDeadline = now.minus(processingTimeout);
        String sql = "SELECT * FROM " + tableName +
            " WHERE (status = ? AND (next_retry_time IS NULL OR next_retry_time <= ?)) " +
            "    OR (status = ? AND update_time <= ?) " +
            "ORDER BY create_time LIMIT ?";

        return jdbcTemplate.query(sql, ROW_MAPPER,
            MessageCompensationRecord.STATUS_PENDING,
            now,
            MessageCompensationRecord.STATUS_PROCESSING,
            processingDeadline,
            limit
        );
    }

    // ==================== 运维扩展能力 ====================

    @Override
    public CompensationStats stats() {
        String sql = "SELECT status, COUNT(*) AS cnt FROM " + tableName + " GROUP BY status";

        long pending = 0;
        long processing = 0;
        long success = 0;
        long failed = 0;

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        for (Map<String, Object> row : rows) {
            Number statusValue = (Number) row.get("status");
            Number countValue = (Number) row.get("cnt");
            if (statusValue == null || countValue == null) {
                continue;
            }
            int status = statusValue.intValue();
            long count = countValue.longValue();
            switch (status) {
                case MessageCompensationRecord.STATUS_PENDING -> pending += count;
                case MessageCompensationRecord.STATUS_PROCESSING -> processing += count;
                case MessageCompensationRecord.STATUS_SUCCESS -> success += count;
                case MessageCompensationRecord.STATUS_FAILED -> failed += count;
                default -> { /* 未知状态不计入，避免误报 */ }
            }
        }

        return new CompensationStats(pending, processing, success, failed);
    }

    /**
     * 将失败（需人工介入）的记录重置为待处理，并清零重试次数
     * <p>
     * limit 上限 500，防止动态 IN 拼接过长或参数过多。
     * <p>
     * 注意：next_retry_time 置为当前时间，下一轮扫描会立即重发。
     * 重发前请先确认 MQ 已恢复，否则这些记录会重新进入重试周期。
     */
    @Override
    public int requeueFailed(int limit) {
        int cappedLimit = Math.min(limit, 500);
        LocalDateTime now = LocalDateTime.now();
        String selectIds = "SELECT id FROM " + tableName +
            " WHERE status = ? ORDER BY create_time LIMIT ?";

        List<Long> ids = jdbcTemplate.queryForList(selectIds, Long.class,
            MessageCompensationRecord.STATUS_FAILED, cappedLimit);

        if (ids.isEmpty()) {
            return 0;
        }

        String placeholders = String.join(", ", Collections.nCopies(ids.size(), "?"));
        // 再带上 status 条件：SELECT 与 UPDATE 之间可能被并发抢走，避免把已重发的记录洗回待处理
        String updateSql = "UPDATE " + tableName +
            " SET status = ?, retry_count = 0, next_retry_time = ?, update_time = ?, error_message = NULL " +
            "WHERE id IN (" + placeholders + ") AND status = ?";

        Object[] args = new Object[ids.size() + 4];
        args[0] = MessageCompensationRecord.STATUS_PENDING;
        args[1] = now;
        args[2] = now;
        for (int i = 0; i < ids.size(); i++) {
            args[i + 3] = ids.get(i);
        }
        args[args.length - 1] = MessageCompensationRecord.STATUS_FAILED;

        return jdbcTemplate.update(updateSql, args);
    }

    @Override
    public List<MessageCompensationRecord> findByStatus(int status, int limit) {
        String sql = "SELECT * FROM " + tableName +
            " WHERE status = ? ORDER BY create_time LIMIT ?";

        return jdbcTemplate.query(sql, ROW_MAPPER, status, limit);
    }

    /**
     * 按 messageId 查询
     * <p>
     * messageId 是 UUID，正常只对应一条；若表上没建唯一索引且存在脏数据，固定返回最早插入的那条，
     * 保证多次查询结果一致。
     */
    @Override
    public MessageCompensationRecord findByMessageId(String messageId) {
        // 显式 ASC：同一 message_id 可能有多条历史记录，必须固定取最早一条，
        // 否则数据库返回顺序变化会让重试逻辑处理到不同记录
        String sql = "SELECT * FROM " + tableName + " WHERE message_id = ? ORDER BY id ASC LIMIT 1";
        
        List<MessageCompensationRecord> results = jdbcTemplate.query(sql, ROW_MAPPER, messageId);
        return results.isEmpty() ? null : results.getFirst();
    }

    /**
     * RowMapper 实现
     */
    private static class MessageCompensationRecordRowMapper implements RowMapper<MessageCompensationRecord> {
        @Override
        public MessageCompensationRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
            MessageCompensationRecord record = new MessageCompensationRecord();
            record.setId(rs.getLong("id"));
            record.setMessageId(rs.getString("message_id"));
            record.setTopic(rs.getString("topic"));
            record.setTag(rs.getString("tag"));
            record.setMessageKey(rs.getString("message_key"));
            record.setMessageBody(rs.getString("message_body"));
            record.setRetryCount(rs.getInt("retry_count"));
            record.setMaxRetryCount(rs.getInt("max_retry_count"));
            record.setStatus(rs.getInt("status"));
            record.setDelayMillis(rs.getLong("delay_millis"));
            record.setErrorMessage(rs.getString("error_message"));
            
            java.sql.Timestamp nextRetryTime = rs.getTimestamp("next_retry_time");
            record.setNextRetryTime(nextRetryTime != null ? nextRetryTime.toLocalDateTime() : null);
            
            java.sql.Timestamp createTime = rs.getTimestamp("create_time");
            record.setCreateTime(createTime != null ? createTime.toLocalDateTime() : null);
            
            java.sql.Timestamp updateTime = rs.getTimestamp("update_time");
            record.setUpdateTime(updateTime != null ? updateTime.toLocalDateTime() : null);
            
            return record;
        }
    }
}
