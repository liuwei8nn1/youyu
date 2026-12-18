package com.youyu.framework.security.encrypt.field.batch;

import com.youyu.framework.security.encrypt.field.FieldCryptoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 字段加密跑批服务
 * <p>
 * 用同一个数据源扫表，把指定列的明文加密写回（ENCRYPT）或把密文解密写回（DECRYPT），
 * 并提供只读统计（SCAN）。适用于：
 * <ul>
 *   <li>新接入加密的存量数据迁移；</li>
 *   <li>密文回滚成明文（下线加密能力）；</li>
 *   <li>上线前核对某列还有多少明文。</li>
 * </ul>
 * 安全约束：
 * <ul>
 *   <li>表名 / 列名只允许 {@code [A-Za-z0-9_]}，防止 SQL 注入；</li>
 *   <li>{@code dryRun} 默认 true，只试算不落库；</li>
 *   <li>逐行更新并记录失败行，单行失败不会中断整批。</li>
 * </ul>
 */
@Slf4j
public class CryptoBatchService {

    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9_]+$");

    /** 密文统一前缀（含确定性模式） */
    private static final String ENVELOPE_LIKE = "yy-v%";

    private static final int SAMPLE_LENGTH = 24;

    private final JdbcTemplate jdbcTemplate;

    private final FieldCryptoService crypto;

    public CryptoBatchService(JdbcTemplate jdbcTemplate, FieldCryptoService crypto) {
        this.jdbcTemplate = jdbcTemplate;
        this.crypto = crypto;
    }

    public CryptoBatchResult run(CryptoBatchTask task) {
        validate(task);
        if (!crypto.isEnabled()) {
            throw new IllegalStateException("字段加密未开启，请先配置 youyu.crypto.enabled=true 和 master-key");
        }
        return switch (task.getMode()) {
            case SCAN -> scan(task);
            case ENCRYPT -> migrate(task, true);
            case DECRYPT -> migrate(task, false);
        };
    }

    private CryptoBatchResult scan(CryptoBatchTask task) {
        String table = quote(task.getTable());
        String column = quote(task.getColumn());

        CryptoBatchResult result = baseResult(task);
        long total = count("SELECT COUNT(*) FROM " + table);
        long encrypted = count("SELECT COUNT(*) FROM " + table
                + " WHERE " + column + " IS NOT NULL AND " + column + " LIKE '" + ENVELOPE_LIKE + "'");
        long empty = count("SELECT COUNT(*) FROM " + table
                + " WHERE " + column + " IS NULL OR " + column + " = ''");
        long plaintext = Math.max(total - encrypted - empty, 0);

        result.setTotal(total);
        result.setProcessed(encrypted);
        result.setSkipped(empty);
        result.addSample("total=" + total + ", encrypted=" + encrypted
                + ", plaintext=" + plaintext + ", empty=" + empty);
        return result;
    }

    private CryptoBatchResult migrate(CryptoBatchTask task, boolean encrypt) {
        String table = quote(task.getTable());
        String column = quote(task.getColumn());
        String idColumn = quote(task.getIdColumn());

        // 处理过的行会从条件中消失，但「不符合密文格式 / 转换后无变化」的行会一直命中，
        // 因此必须用主键游标推进，不能只依赖 LIMIT
        String condition = encrypt
                ? column + " IS NOT NULL AND " + column + " <> '' AND " + column + " NOT LIKE '" + ENVELOPE_LIKE + "'"
                : column + " IS NOT NULL AND " + column + " LIKE '" + ENVELOPE_LIKE + "'";
        // batchSize 在 validate 中已校验为正整数（内部配置，非外部输入），直接内联行数上限
        String selectSql = "SELECT " + idColumn + " AS __id, " + column + " AS __value FROM " + table
                + " WHERE " + condition + " AND " + idColumn + " > ? ORDER BY " + idColumn
                + " LIMIT " + task.getBatchSize();
        // 更新密文同时刷新 update_time（数据库不再有 ON UPDATE CURRENT_TIMESTAMP，由 SQL 显式维护）
        String updateSql = "UPDATE " + table + " SET " + column + " = ?, update_time = CURRENT_TIMESTAMP WHERE " + idColumn + " = ?";

        CryptoBatchResult result = baseResult(task);
        result.setTotal(count("SELECT COUNT(*) FROM " + table + " WHERE " + condition));

        long lastId = 0L;
        while (true) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(selectSql, lastId);
            if (rows.isEmpty()) {
                break;
            }
            for (Map<String, Object> row : rows) {
                Object id = row.get("__id");
                if (id instanceof Number number) {
                    lastId = Math.max(lastId, number.longValue());
                }
                Object raw = row.get("__value");
                if (raw == null) {
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }
                try {
                    String value = raw.toString();
                    String converted = encrypt
                            ? crypto.encrypt(value, task.getContext(), task.isDeterministic())
                            : crypto.decrypt(value, task.getContext());
                    // 解密模式下可能是「yy-v 开头但并非合法密文」的普通数据，不能反复写回
                    if (converted.equals(value)) {
                        result.setSkipped(result.getSkipped() + 1);
                        continue;
                    }
                    if (task.isDryRun()) {
                        result.addSample("id=" + id + " -> " + abbreviate(converted));
                    } else {
                        jdbcTemplate.update(updateSql, converted, id);
                    }
                    result.setProcessed(result.getProcessed() + 1);
                } catch (RuntimeException e) {
                    result.setFailed(result.getFailed() + 1);
                    result.addError("id=" + id + ": " + e.getMessage());
                }
            }
            if (task.isDryRun()) {
                // 不落库时只试算第一批，避免长时间占用连接
                break;
            }
        }
        return result;
    }

    private CryptoBatchResult baseResult(CryptoBatchTask task) {
        CryptoBatchResult result = new CryptoBatchResult();
        result.setMode(task.getMode());
        result.setTable(task.getTable());
        result.setColumn(task.getColumn());
        result.setDryRun(task.isDryRun());
        return result;
    }

    private long count(String sql) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }

    private static void validate(CryptoBatchTask task) {
        if (task == null || task.getMode() == null) {
            throw new IllegalArgumentException("跑批任务缺少 mode");
        }
        requireIdentifier(task.getTable(), "table");
        requireIdentifier(task.getColumn(), "column");
        requireIdentifier(task.getIdColumn(), "idColumn");
        if (task.getContext() == null || task.getContext().isBlank()) {
            throw new IllegalArgumentException("跑批任务缺少 context（必须与 DO 注解一致）");
        }
        if (task.getBatchSize() <= 0) {
            throw new IllegalArgumentException("batchSize 必须大于 0");
        }
    }

    private static void requireIdentifier(String value, String name) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException(name + " 仅允许字母、数字、下划线: " + value);
        }
    }

    private static String quote(String identifier) {
        return "\"" + identifier + "\"";
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "null";
        }
        return value.length() <= SAMPLE_LENGTH ? value : value.substring(0, SAMPLE_LENGTH) + "...";
    }
}
