package com.youyu.framework.datasource.mybatis;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code String} ↔ PostgreSQL {@code JSONB} 类型处理器
 * <p>
 * 用于「列为 {@code JSONB}、Java 侧仍用 {@code String} 自己序列化」的字段。
 * 写入按 {@link Types#OTHER} 绑定（驱动以 unknown 发送，PG 按列类型推断成 jsonb），
 * 读取仍走 {@code getString} 拿 JSON 文本 —— 不需要引 {@code PGobject}，业务侧也不用换成 Map / Object。
 * <p>
 * 只用在字段级（{@code @TableField(typeHandler = ...)}），不要全局注册 {@code String.class}：
 * 全局注册会让所有字符串参数都以 unknown 发出，等于把 {@code stringtype=unspecified} 又搬回来。
 */
public class JsonbStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType) throws SQLException {
        ps.setObject(i, parameter, Types.OTHER);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
