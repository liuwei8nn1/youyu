package com.youyu.framework.mq.enhancer.dlq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 死信仓储 JDBC 实现
 * <p>
 * 参考 {@code JdbcMessageCompensationRepository} 的设计模式：
 * 表名白名单校验 + 静态 RowMapper + 显式 SQL。
 */
public class JdbcDeadLetterRepository implements DeadLetterRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final String tableName;

    /** 表名会直接拼接进 SQL，只允许合法标识符字符 */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    private static final RowMapper<DeadLetterRecord> ROW_MAPPER = new DeadLetterRowMapper();

    public JdbcDeadLetterRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper, String tableName) {
        if (tableName == null || !TABLE_NAME_PATTERN.matcher(tableName).matches()) {
            throw new IllegalArgumentException(
                    "非法的死信队列表名：" + tableName + "，只允许字母、数字与下划线（它会直接拼接进 SQL）");
        }
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.tableName = tableName;
    }

    // ==================== 基本 CRUD ====================

    @Override
    public void save(DeadLetterRecord record) {
        String sql = "INSERT INTO " + tableName +
                " (message_id, topic, consumer_group, payload, headers_json, final_retry_count, " +
                "last_error_message, error_stack_trace, mq_backend, dead_at, status, " +
                "replayed_at, replay_by, create_time, update_time) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        jdbcTemplate.update(sql,
                record.getMessageId(),
                record.getTopic(),
                record.getConsumerGroup(),
                record.getPayload(),
                record.getHeadersJson(),
                record.getFinalRetryCount(),
                record.getLastErrorMessage(),
                record.getErrorStackTrace(),
                record.getMqBackend(),
                record.getDeadAt(),
                record.getStatus(),
                record.getReplayedAt(),
                record.getReplayBy(),
                record.getCreateTime(),
                record.getUpdateTime()
        );
    }

    @Override
    public Optional<DeadLetterRecord> findById(Long id) {
        String sql = "SELECT * FROM " + tableName + " WHERE id = ?";
        List<DeadLetterRecord> results = jdbcTemplate.query(sql, ROW_MAPPER, id);
        return results.isEmpty() ? Optional.empty() : Optional.of(results.getFirst());
    }

    @Override
    public List<DeadLetterRecord> findPendingByTopic(String topic, int limit) {
        String sql = "SELECT * FROM " + tableName +
                " WHERE topic = ? AND status = ? ORDER BY dead_at ASC LIMIT ?";
        return jdbcTemplate.query(sql, ROW_MAPPER, topic, DeadLetterRecord.STATUS_PENDING, limit);
    }

    @Override
    public List<DeadLetterRecord> findPending(int limit) {
        String sql = "SELECT * FROM " + tableName +
                " WHERE status = ? ORDER BY dead_at ASC LIMIT ?";
        return jdbcTemplate.query(sql, ROW_MAPPER, DeadLetterRecord.STATUS_PENDING, limit);
    }

    @Override
    public PageResult<DeadLetterRecord> findByCondition(
            String topic, Integer status,
            LocalDateTime from, LocalDateTime to,
            int page, int size) {

        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();

        if (topic != null && !topic.isBlank()) {
            where.append("topic LIKE ? AND ");
            args.add("%" + topic + "%");
        }
        if (status != null) {
            where.append("status = ? AND ");
            args.add(status);
        }
        if (from != null) {
            where.append("dead_at >= ? AND ");
            args.add(from);
        }
        if (to != null) {
            where.append("dead_at <= ? AND ");
            args.add(to);
        }
        // 去掉末尾的 "AND "
        if (!where.isEmpty()) {
            where.setLength(where.length() - 5);
        }

        String whereClause = where.isEmpty() ? "" : "WHERE " + where;

        // count
        String countSql = "SELECT COUNT(*) FROM " + tableName + " " + whereClause;
        long total = jdbcTemplate.queryForObject(countSql, Long.class, args.toArray());

        // data
        int offset = Math.max(page - 1, 0) * size;
        String dataSql = "SELECT * FROM " + tableName + " " + whereClause +
                " ORDER BY dead_at DESC LIMIT ? OFFSET ?";
        List<Object> dataArgs = new ArrayList<>(args);
        dataArgs.add(size);
        dataArgs.add(offset);
        List<DeadLetterRecord> records = jdbcTemplate.query(dataSql, ROW_MAPPER, dataArgs.toArray());

        return new PageResult<>(total, records);
    }

    @Override
    public void update(DeadLetterRecord record) {
        String sql = "UPDATE " + tableName +
                " SET message_id = ?, topic = ?, consumer_group = ?, payload = ?, headers_json = ?, " +
                "final_retry_count = ?, last_error_message = ?, error_stack_trace = ?, mq_backend = ?, " +
                "dead_at = ?, status = ?, replayed_at = ?, replay_by = ?, update_time = ? " +
                "WHERE id = ?";

        jdbcTemplate.update(sql,
                record.getMessageId(),
                record.getTopic(),
                record.getConsumerGroup(),
                record.getPayload(),
                record.getHeadersJson(),
                record.getFinalRetryCount(),
                record.getLastErrorMessage(),
                record.getErrorStackTrace(),
                record.getMqBackend(),
                record.getDeadAt(),
                record.getStatus(),
                record.getReplayedAt(),
                record.getReplayBy(),
                record.getUpdateTime(),
                record.getId()
        );
    }

    @Override
    public void deleteById(Long id) {
        String sql = "DELETE FROM " + tableName + " WHERE id = ?";
        jdbcTemplate.update(sql, id);
    }

    @Override
    public int deleteOlderThan(LocalDateTime before, List<Integer> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(", ", java.util.Collections.nCopies(statuses.size(), "?"));
        String sql = "DELETE FROM " + tableName +
                " WHERE dead_at < ? AND status IN (" + placeholders + ")";
        List<Object> args = new ArrayList<>();
        args.add(before);
        args.addAll(statuses);
        return jdbcTemplate.update(sql, args.toArray());
    }

    // ==================== RowMapper ====================

    /**
     * 将 headersJson 反序列化为 Map 的工具方法（仅供外部需要时使用）
     */
    public Map<String, String> parseHeaders(String headersJson) {
        if (headersJson == null || headersJson.isBlank()) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(headersJson, new TypeReference<Map<String, String>>() {});
        } catch (JsonProcessingException e) {
            return new HashMap<>();
        }
    }

    /**
     * 将 headers Map 序列化为 JSON 的工具方法
     */
    public String serializeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(headers);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /**
     * 静态 RowMapper，避免每次查询都 new
     */
    private static class DeadLetterRowMapper implements RowMapper<DeadLetterRecord> {
        @Override
        public DeadLetterRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
            DeadLetterRecord record = new DeadLetterRecord();
            record.setId(rs.getLong("id"));
            record.setMessageId(rs.getString("message_id"));
            record.setTopic(rs.getString("topic"));
            record.setConsumerGroup(rs.getString("consumer_group"));
            record.setPayload(rs.getString("payload"));
            record.setHeadersJson(rs.getString("headers_json"));
            record.setFinalRetryCount(rs.getInt("final_retry_count"));
            record.setLastErrorMessage(rs.getString("last_error_message"));
            record.setErrorStackTrace(rs.getString("error_stack_trace"));
            record.setMqBackend(rs.getString("mq_backend"));
            record.setStatus(rs.getInt("status"));
            record.setReplayBy(rs.getString("replay_by"));

            Timestamp deadAt = rs.getTimestamp("dead_at");
            record.setDeadAt(deadAt != null ? deadAt.toLocalDateTime() : null);

            Timestamp replayedAt = rs.getTimestamp("replayed_at");
            record.setReplayedAt(replayedAt != null ? replayedAt.toLocalDateTime() : null);

            Timestamp createTime = rs.getTimestamp("create_time");
            record.setCreateTime(createTime != null ? createTime.toLocalDateTime() : null);

            Timestamp updateTime = rs.getTimestamp("update_time");
            record.setUpdateTime(updateTime != null ? updateTime.toLocalDateTime() : null);

            return record;
        }
    }
}
