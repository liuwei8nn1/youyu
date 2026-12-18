package com.youyu.basics.infrastructure.message.persistence.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.SqlSource;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.Configuration;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
/**
 * 只验证注解里的动态 SQL 能被 MyBatis 正常解析（不连库）。
 * <p>
 * 可见性片段被四个查询共用，任何一处 `<` 未转义或 `<if>` / `<foreach>` 写错，
 * 都会在应用启动时炸；这个测试把这类问题提前到单测阶段。
 */
public class MessageMapperSqlTest {

    @Test
    public void countUnreadScriptShouldBeParsable() throws Exception {
        assertParsable("countUnread",
                Integer.class, Long.class, Long.class, List.class, Integer.class, Integer.class);
    }

    @Test
    public void markAllReadScriptShouldBeParsable() throws Exception {
        assertParsable("markAllRead",
                Integer.class, Long.class, Long.class, List.class, Integer.class, Integer.class);
    }

    @Test
    public void selectVisibleByIdScriptShouldBeParsable() throws Exception {
        assertParsable("selectVisibleById",
                Long.class, Integer.class, Long.class, Long.class, List.class, Integer.class, Integer.class);
    }

    @Test
    public void selectVisiblePageScriptShouldBeParsable() throws Exception {
        assertParsable("selectVisiblePage",
                com.baomidou.mybatisplus.core.metadata.IPage.class,
                Integer.class, Long.class, Long.class, List.class, Integer.class, Integer.class);
    }

    @Test
    public void visibleSqlShouldRenderRoleBranchForStaff() throws Exception {
        Method method = MessageMapper.class.getMethod("countUnread",
                Integer.class, Long.class, Long.class, List.class, Integer.class, Integer.class);
        SqlSource sqlSource = new XMLLanguageDriver().createSqlSource(
                new Configuration(), String.join(" ", sqlOf(method)), Object.class);

        Map<String, Object> params = new HashMap<>();
        params.put("userType", 2);
        params.put("merchantId", 1L);
        params.put("sid", 9L);
        params.put("roleIds", List.of(3L));
        params.put("messageKind", null);
        params.put("category", null);

        BoundSql boundSql = sqlSource.getBoundSql(params);
        assertFalse(boundSql.getSql().contains("WHEREt."));
        assertTrue(boundSql.getSql().contains("t.audience_type = 2"));
        assertTrue(boundSql.getSql().contains("t.audience_value @> jsonb_build_array(CAST(? AS TEXT))"));
        assertTrue(boundSql.getSql().contains("t.publish_time <= CURRENT_TIMESTAMP"));
    }

    private void assertParsable(String methodName, Class<?>... parameterTypes) throws Exception {
        Method method = MessageMapper.class.getMethod(methodName, parameterTypes);
        String[] sql = sqlOf(method);
        assertNotNull("缺少 @Select/@Insert: " + methodName, sql);
        String script = String.join(" ", sql);
        assertNotNull(new XMLLanguageDriver().createSqlSource(new Configuration(), script, Object.class));
    }

    private String[] sqlOf(Method method) {
        Select select = method.getAnnotation(Select.class);
        if (select != null) {
            return select.value();
        }
        Insert insert = method.getAnnotation(Insert.class);
        return insert == null ? null : insert.value();
    }
}
