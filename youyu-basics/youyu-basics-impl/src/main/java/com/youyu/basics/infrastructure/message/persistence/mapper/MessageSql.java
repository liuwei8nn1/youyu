package com.youyu.basics.infrastructure.message.persistence.mapper;

/**
 * 消息可见性 SQL 片段。
 * <p>
 * 分页、详情、未读数、全部已读四处必须共用同一份判定，避免各写一套后逐渐走偏。
 * 片段以 {@code t} 作为 {@code yy_message} 的别名，入参为扁平的 {@code @Param}：
 * {@code userType}、{@code merchantId}、{@code roleIds}、{@code sid} 是当前用户身份，
 * {@code messageKind}、{@code category} 为可选过滤，null 时不生效。
 * 时间窗口统一以数据库 {@code CURRENT_TIMESTAMP} 为准，不依赖应用服务器时钟。
 */
final class MessageSql {

    private MessageSql() {
    }

    /**
     * 当前用户对某条消息是否可见。
     * <p>
     * 注意 {@code audience_type=1}（全部）没有额外条件；{@code audience_type=3}（指定商户）
     * 取 {@code audience_value}（JSONB 数组）中的商户 ID 与当前身份所属商户比对；
     * 角色分支同理（{@code @>} 是 PostgreSQL JSONB 包含运算符，标准 SQL 无等价运算符）。
     */
    static final String VISIBLE = """
            t.status = 1
            AND t.target_user_type = #{userType}
            AND t.sender_merchant_id IN (0, #{merchantId})
            AND t.publish_time &lt;= CURRENT_TIMESTAMP
            AND (t.expire_time IS NULL OR t.expire_time > CURRENT_TIMESTAMP)
            <if test="messageKind != null">
                AND t.message_kind = #{messageKind}
            </if>
            <if test="category != null">
                AND t.category = #{category}
            </if>
            AND (
                t.audience_type = 1
                <if test="userType == 2 and roleIds != null and roleIds.size() > 0">
                    OR (t.audience_type = 2 AND (
                        <foreach collection="roleIds" item="roleId" separator=" OR ">
                            t.audience_value @> jsonb_build_array(CAST(#{roleId} AS TEXT))
                        </foreach>
                    ))
                </if>
                <if test="merchantId != null and merchantId > 0">
                    OR (t.audience_type = 3 AND t.audience_value @> jsonb_build_array(CAST(#{merchantId} AS TEXT)))
                </if>
                OR (t.audience_type = 4 AND EXISTS (
                    SELECT 1 FROM yy_message_audience a
                    WHERE a.message_id = t.id AND a.identity_id = #{sid}
                ))
            )
            """;
}