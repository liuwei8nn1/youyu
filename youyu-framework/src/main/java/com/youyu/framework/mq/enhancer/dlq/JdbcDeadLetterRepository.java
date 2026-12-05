package com.youyu.framework.mq.enhancer.dlq;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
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
    private final JsonMapper objectMapper;
    private final String tableName;

    /** 表名会直接拼接进 SQL，只允许合法标识符字符 */
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]+");

    private static final RowMapper<DeadLetterRecord> ROW_MAPPER =
            new DeadLetterRowMapper(true);
    /** 列表查询不取 payload / headers / 堆栈，避免大字段拖慢分页 */
    private static final RowMapper<DeadLetterRecord> ROW_MAPPER_WITHOUT_DETAIL =
            new DeadLetterRowMapper(false);

    public JdbcDeadLetterRepository(JdbcTemplate jdbcTemplate, JsonMapper objectMapper, String tableName) {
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
                " (message_id, service_name, topic, tag, message_key, consumer_group, payload, headers_json, " +
                "final_retry_count, last_error_message, error_stack_trace, mq_backend, dead_at, status, " +
                "replayed_at, replay_by, create_time, update_time) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        jdbcTemplate.update(sql,
                record.getMessageId(),
                record.getServiceName() != null ? record.getServiceName() : "",
                record.getTopic(),
                record.getTag(),
                record.getMessageKey(),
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
    public Optional<DeadLetterRecord> findById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT * FROM " + tableName + " WHERE id = ? AND service_name = ?";
        List<DeadLetterRecord> results = jdbcTemplate.query(sql, ROW_MAPPER, id, serviceName);
        return results.isEmpty() ? Optional.empty() : Optional.of(results.getFirst());
    }

    @Override
    public List<DeadLetterRecord> findPending(String serviceName, int limit) {
        if (serviceName == null || serviceName.isBlank()) {
            return List.of();
        }
        String sql = "SELECT * FROM " + tableName +
                " WHERE service_name = ? AND status = ? ORDER BY dead_at ASC LIMIT ?";
        return jdbcTemplate.query(sql, ROW_MAPPER, serviceName, DeadLetterRecord.STATUS_PENDING, limit);
    }

    @Override
    public PageResult<DeadLetterRecord> findByCondition(
            String serviceName, DeadLetterQuery query, int page, int size) {

        StringBuilder where = new StringBuilder(" WHERE service_name = ?");
        List<Object> args = new ArrayList<>();
        args.add(serviceName);

        if (query != null) {
            if (query.getStatus() != null) {
                where.append(" AND status = ?");
                args.add(query.getStatus());
            }
            if (hasText(query.getTopic())) {
                where.append(" AND topic LIKE ?");
                args.add("%" + query.getTopic().trim() + "%");
            }
            if (hasText(query.getKeyword())) {
                where.append(" AND (message_id LIKE ? OR message_key LIKE ?)");
                String like = "%" + query.getKeyword().trim() + "%";
                args.add(like);
                args.add(like);
            }
            if (query.getStartTime() != null) {
                where.append(" AND dead_at >= ?");
                args.add(query.getStartTime());
            }
            if (query.getEndTime() != null) {
                where.append(" AND dead_at <= ?");
                args.add(query.getEndTime());
            }
        }

        String countSql = "SELECT COUNT(*) FROM " + tableName + where;
        Long total = jdbcTemplate.queryForObject(countSql, Long.class, args.toArray());

        int effectivePage = Math.max(page, 1);
        int offset = (effectivePage - 1) * size;
        String dataSql = "SELECT id, message_id, service_name, topic, tag, message_key, consumer_group, " +
                "final_retry_count, last_error_message, mq_backend, dead_at, status, replayed_at, replay_by, " +
                "create_time, update_time FROM " + tableName + where +
                " ORDER BY dead_at DESC, id DESC LIMIT ? OFFSET ?";
        List<Object> dataArgs = new ArrayList<>(args);
        dataArgs.add(size);
        dataArgs.add(offset);
        List<DeadLetterRecord> records =
                jdbcTemplate.query(dataSql, ROW_MAPPER_WITHOUT_DETAIL, dataArgs.toArray());

        return new PageResult<>(total == null ? 0L : total, records);
    }

    @Override
    public void update(DeadLetterRecord record) {
        String sql = "UPDATE " + tableName +
                " SET message_id = ?, service_name = ?, topic = ?, tag = ?, message_key = ?, consumer_group = ?, " +
                "payload = ?, headers_json = ?, final_retry_count = ?, last_error_message = ?, " +
                "error_stack_trace = ?, mq_backend = ?, dead_at = ?, status = ?, replayed_at = ?, " +
                "replay_by = ?, update_time = ? " +
                "WHERE id = ?";

        jdbcTemplate.update(sql,
                record.getMessageId(),
                record.getServiceName(),
                record.getTopic(),
                record.getTag(),
                record.getMessageKey(),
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
    public int deleteById(Long id, String serviceName) {
        if (id == null || serviceName == null || serviceName.isBlank()) {
            return 0;
        }
        String sql = "DELETE FROM " + tableName + " WHERE id = ? AND service_name = ?";
        return jdbcTemplate.update(sql, id, serviceName);
    }

    @Override
    public int deleteOlderThan(LocalDateTime before, List<Integer> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(", ", Collections.nCopies(statuses.size(), "?"));
        String sql = "DELETE FROM " + tableName +
                " WHERE dead_at < ? AND status IN (" + placeholders + ")";
        List<Object> args = new ArrayList<>();
        args.add(before);
        args.addAll(statuses);
        return jdbcTemplate.update(sql, args.toArray());
    }

    @Override
    public Map<Integer, Long> countByStatus(String serviceName) {
        if (serviceName == null || serviceName.isBlank()) {
            return Map.of();
        }
        String sql = "SELECT status, COUNT(*) AS cnt FROM " + tableName
                + " WHERE service_name = ? GROUP BY status";
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            int status = rs.getInt("status");
            long cnt = rs.getLong("cnt");
            return Map.entry(status, cnt);
        }, serviceName).stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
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
        } catch (JacksonException e) {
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
        } catch (JacksonException e) {
            return null;
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * 静态 RowMapper，避免每次查询都 new
     */
    private static class DeadLetterRowMapper implements RowMapper<DeadLetterRecord> {

        private final boolean withDetail;

        private DeadLetterRowMapper(boolean withDetail) {
            this.withDetail = withDetail;
        }

        @Override
        public DeadLetterRecord mapRow(ResultSet rs, int rowNum) throws SQLException {
            DeadLetterRecord record = new DeadLetterRecord();
            record.setId(rs.getLong("id"));
            record.setMessageId(rs.getString("message_id"));
            record.setServiceName(rs.getString("service_name"));
            record.setTopic(rs.getString("topic"));
            record.setTag(rs.getString("tag"));
            record.setMessageKey(rs.getString("message_key"));
            record.setConsumerGroup(rs.getString("consumer_group"));
            if (withDetail) {
                record.setPayload(rs.getString("payload"));
                record.setHeadersJson(rs.getString("headers_json"));
                record.setErrorStackTrace(rs.getString("error_stack_trace"));
            }
            record.setFinalRetryCount(rs.getInt("final_retry_count"));
            record.setLastErrorMessage(rs.getString("last_error_message"));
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
