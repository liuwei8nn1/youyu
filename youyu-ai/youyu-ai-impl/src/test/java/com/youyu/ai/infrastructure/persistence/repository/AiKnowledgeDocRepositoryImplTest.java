package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.KnowledgeDocTitle;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocTitleDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiKnowledgeDocMapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * READY 资料标题投影查询回归：SQL 只投影 kb_id + title，返回独立轻量 DO，
 * 仓储不得再走完整资料转换器（否则未查询的切块参数拆箱会 NPE，导致规划静默降级）。
 */
class AiKnowledgeDocRepositoryImplTest {

    @Test
    @DisplayName("标题投影查询：只查 kb_id/title + 仓储转换不依赖切块参数字段")
    void readyTitleProjectionDoesNotUseFullDocConverter() throws Exception {
        Method method = AiKnowledgeDocMapper.class.getMethod("selectReadyTitlesByKbIds", List.class, int.class);
        Select select = method.getAnnotation(Select.class);
        String sql = String.join(" ", select.value());
        assertTrue(sql.contains("SELECT kb_id, title"), "SQL 只应投影 kb_id + title: " + sql);
        assertFalse(sql.contains("target_chars"), "SQL 不应查询切块参数字段");
        ParameterizedType returnType = (ParameterizedType) method.getGenericReturnType();
        assertEquals(AiKnowledgeDocTitleDO.class, returnType.getActualTypeArguments()[0],
                "Mapper 返回类型应为独立轻量投影对象，而不是完整 AiKnowledgeDocDO");

        AiKnowledgeDocMapper mapper = mock(AiKnowledgeDocMapper.class);
        AiKnowledgeDocTitleDO row = new AiKnowledgeDocTitleDO();
        row.setKbId(10L);
        row.setTitle("退换货规则");
        when(mapper.selectReadyTitlesByKbIds(List.of(10L), 5)).thenReturn(List.of(row));

        AiKnowledgeDocRepositoryImpl repository = new AiKnowledgeDocRepositoryImpl();
        ReflectionTestUtils.setField(repository, "baseDao", mapper);

        List<KnowledgeDocTitle> titles = repository.findReadyTitlesByKbIds(List.of(10L), 5);

        assertEquals(List.of(new KnowledgeDocTitle(10L, "退换货规则")), titles);
        verify(mapper).selectReadyTitlesByKbIds(List.of(10L), 5);
    }
}
