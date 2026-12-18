package com.youyu.framework.datasource.mybatis;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@code Boolean} ↔ PostgreSQL {@code SMALLINT}（0 / 1）类型处理器
 * <p>
 * 项目规范中布尔列统一是 {@code SMALLINT NOT NULL DEFAULT 0/1}（不是 PG 的 {@code boolean}），
 * 但实体与查询条件用 {@code Boolean}。MySQL 驱动会隐式把 boolean 参数转成 tinyint，
 * PostgreSQL 不会：直接绑定 boolean 生成 {@code column "xxx" is of type smallint but expression is of type boolean}。
 * 这里统一按 1/0 读写，覆盖实体字段、Wrapper 条件等所有经过 MyBatis 的 Boolean 参数。
 */
public class BooleanSmallintTypeHandler extends BaseTypeHandler<Boolean> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Boolean parameter, JdbcType jdbcType) throws SQLException {
        ps.setShort(i, (short) (parameter ? 1 : 0));
    }

    @Override
    public Boolean getNullableResult(ResultSet rs, String columnName) throws SQLException {
        final short value = rs.getShort(columnName);
        return rs.wasNull() ? null : value != 0;
    }

    @Override
    public Boolean getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        final short value = rs.getShort(columnIndex);
        return rs.wasNull() ? null : value != 0;
    }

    @Override
    public Boolean getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        final short value = cs.getShort(columnIndex);
        return cs.wasNull() ? null : value != 0;
    }
}
