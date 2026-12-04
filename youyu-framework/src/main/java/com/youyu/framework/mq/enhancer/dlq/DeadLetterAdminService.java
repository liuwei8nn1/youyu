package com.youyu.framework.mq.enhancer.dlq;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.mq.config.YouYuMqProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 死信运维服务
 */
@Slf4j
public class DeadLetterAdminService {

    private final DeadLetterRepository deadLetterRepository;
    private final YouYuMqProperties properties;
    private final JdbcTemplate jdbcTemplate;

    public DeadLetterAdminService(DeadLetterRepository deadLetterRepository,
                                  YouYuMqProperties properties,
                                  JdbcTemplate jdbcTemplate) {
        this.deadLetterRepository = deadLetterRepository;
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 分页条件查询
     */
    public DeadLetterRepository.PageResult<DeadLetterRecord> find(
            String topic, Integer status,
            LocalDateTime from, LocalDateTime to,
            int page, int size) {
        return deadLetterRepository.findByCondition(topic, status, from, to, page, size);
    }

    /**
     * 标记为忽略，不再重放
     */
    public void markIgnored(Long id) {
        var opt = deadLetterRepository.findById(id);
        if (opt.isEmpty()) {
            log.warn("[DLQ] 标记忽略失败，未找到记录: id={}", id);
            return;
        }
        DeadLetterRecord record = opt.get();
        record.markIgnored();
        deadLetterRepository.update(record);
        log.info("[DLQ] 已标记忽略: id={}", id);
    }

    /**
     * 清理 N 天前的已处理记录（status in 1, 3）
     */
    public int cleanupBeforeDays(int days) {
        LocalDateTime before = LocalDateTime.now().minusDays(days);
        int affected = deadLetterRepository.deleteOlderThan(before,
                List.of(DeadLetterRecord.STATUS_REPLAYED, DeadLetterRecord.STATUS_IGNORED));
        log.info("[DLQ] 清理完成: before={}, 影响行数={}", before, affected);
        return affected;
    }

    /**
     * 统计各状态数量
     */
    public Map<Integer, Long> countByStatus() {
        // 通过 Repository 中存的表名来拼 SQL（Repository 已持有 tableName）
        // 这里偷懒：直接让 Repository 暴露一个 tableName，不行则通过 jdbcTemplate 反查
        // 由于 Repository 接口没有暴露 tableName，这里用属性中配置的 tableName
        String tableName = properties.getDlq().getTableName();

        // 安全起见校验一下
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("[A-Za-z0-9_]+");
        if (!p.matcher(tableName).matches()) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.DEAD_LETTER_TABLE_INVALID, tableName));
        }

        String sql = "SELECT status, COUNT(*) AS cnt FROM " + tableName + " GROUP BY status";
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            int status = rs.getInt("status");
            long cnt = rs.getLong("cnt");
            return Map.entry(status, cnt);
        }).stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
