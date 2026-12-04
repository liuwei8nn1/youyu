package com.youyu.common.util;

import java.util.Set;
import java.util.regex.Pattern;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;

/**
 * SQL 注入防护工具类
 * <p>
 * MyBatis-Plus 参数化查询（{@code #{}}）已挡住绝大部分注入，本工具类针对的是
 * <b>无法参数化、必须拼接</b>的场景：动态排序字段、动态表名/列名、group by 字段等。
 * <p>
 * 用法约定：业务里凡是出现 {@code ${}} 或手拼 SQL 的地方，涉及的字段/表名
 * 必须先经本工具类校验，未通过直接抛异常，不允许落到 SQL 中。
 *
 * <pre>{@code
 * // 动态排序字段：只能从白名单取值
 * String orderBy = SqlSafeUtils.orderBy(req.getOrderBy(), Set.of("create_time", "price", "sales"));
 *
 * // 动态表名/列名：合法性校验（字母数字下划线）
 * String table = SqlSafeUtils.identifier(req.getTableName());
 * }</pre>
 *
 * @author demo
 */
public final class SqlSafeUtils {

    /** 合法标识符：仅字母、数字、下划线（列名/表名不允许多余字符，杜绝拼接注入） */
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9_]+$");

    /** 排序方向：只允许 ASC / DESC */
    private static final Pattern DIRECTION = Pattern.compile("^(?i)(asc|desc)$");

    private SqlSafeUtils() {
    }

    /**
     * 校验动态排序字段，返回可直接拼接的 order by 片段（字段 + 方向）。
     * <p>
     * 字段必须在白名单内，方向只能是 ASC/DESC。两者任一不合法即抛异常，
     * 从根本上防止 order by 注入。
     *
     * @param field      待排序字段，形如 {@code create_time} 或 {@code create_time desc}
     * @param whitelist  允许的字段白名单（不含方向）
     * @param defaultField 字段缺失或为空时的默认字段（可为 null，表示不允许为空）
     * @return 合法排序片段，形如 {@code create_time desc}
     */
    public static String orderBy(String field, Set<String> whitelist, String defaultField) {
        if (!StringUtil.notBlank(field)) {
            if (defaultField != null && whitelist != null && whitelist.contains(defaultField)) {
                return defaultField;
            }
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_SORT_FIELD_REQUIRED));
        }

        String[] parts = field.trim().split("\\s+");
        String column = parts[0];
        String direction = "asc";

        if (parts.length > 2) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_SORT_FIELD_INVALID, field));
        }
        if (parts.length == 2) {
            if (!DIRECTION.matcher(parts[1]).matches()) {
                throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_SORT_DIRECTION_INVALID, parts[1]));
            }
            direction = parts[1].toLowerCase();
        }

        if (whitelist == null || !whitelist.contains(column)) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_SORT_FIELD_NOT_ALLOWED, column));
        }

        return column + " " + direction;
    }

    /**
     * 校验表名/列名等 SQL 标识符的合法性。
     * <p>
     * 只允许字母、数字、下划线，且不能为空。用于动态表名、动态列名等
     * 无法参数化的场景。返回去除空白后的原标识符，便于直接拼接。
     *
     * @param identifier 待校验标识符
     * @return 校验通过的标识符
     * @throws IllegalArgumentException 标识符为空或含非法字符
     */
    public static String identifier(String identifier) {
        if (!StringUtil.notBlank(identifier)) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_IDENTIFIER_REQUIRED));
        }
        String cleaned = identifier.trim();
        if (!IDENTIFIER.matcher(cleaned).matches()) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_IDENTIFIER_INVALID, identifier));
        }
        return cleaned;
    }

    /**
     * 从白名单中校验并返回标识符（比 {@link #identifier(String)} 更严格：必须命中白名单）。
     * 适用于取值空间有限、可枚举的动态字段。
     *
     * @param value      待校验值
     * @param whitelist  允许的取值集合
     * @return 命中白名单的原始值
     */
    public static String whitelist(String value, Set<String> whitelist) {
        if (value == null || whitelist == null || !whitelist.contains(value)) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.SQL_VALUE_NOT_ALLOWED, value));
        }
        return value;
    }
}
