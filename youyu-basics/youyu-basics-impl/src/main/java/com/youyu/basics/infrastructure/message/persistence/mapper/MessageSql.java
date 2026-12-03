package com.youyu.basics.infrastructure.message.persistence.mapper;

/**
 * 消息可见性 SQL 片段。
 * <p>
 * 分页、详情、未读数、全部已读四处必须共用同一份判定，避免各写一套后逐渐走偏。
 * 片段以 {@code m} 作为 {@code yy_message} 的别名，入参为扁平的 {@code @Param}：
 * {@code userType}、{@code merchantId}、{@code roleIds}、{@code sid} 是当前用户身份，
 * {@code messageKind}、{@code category} 为可选过滤，null 时不生效。
 * 时间窗口统一以数据库 {@code NOW()} 为准，不依赖应用服务器时钟。
 */
final class MessageSql {

    private MessageSql() {
    }

    /**
     * 当前用户对某条消息是否可见。
     * <p>
     * 注意 {@code audience_type=1}（全部）没有额外条件；{@code audience_type=3}（指定商户）
     * 取 {@code audience_value} 中的商户 ID 与当前身份所属商户比对。
     */
    static final String VISIBLE = """
            m.status = 1
            AND m.target_user_type = #{userType}
            AND m.sender_merchant_id IN (0, #{merchantId})
            AND m.publish_time &lt;= NOW()
            AND (m.expire_time IS NULL OR m.expire_time > NOW())
            <if test="messageKind != null">
                AND m.message_kind = #{messageKind}
            </if>
            <if test="category != null">
                AND m.category = #{category}
            </if>
            AND (
                m.audience_type = 1
                <if test="userType == 2 and roleIds != null and roleIds.size() > 0">
                    OR (m.audience_type = 2 AND (
                        <foreach collection="roleIds" item="roleId" separator=" OR ">
                            JSON_CONTAINS(m.audience_value, JSON_QUOTE(CAST(#{roleId} AS CHAR)))
                        </foreach>
                    ))
                </if>
                <if test="merchantId != null and merchantId > 0">
                    OR (m.audience_type = 3 AND JSON_CONTAINS(m.audience_value, JSON_QUOTE(CAST(#{merchantId} AS CHAR))))
                </if>
                OR (m.audience_type = 4 AND EXISTS (
                    SELECT 1 FROM yy_message_audience a
                    WHERE a.message_id = m.id AND a.identity_id = #{sid}
                ))
            )
            """;
}
