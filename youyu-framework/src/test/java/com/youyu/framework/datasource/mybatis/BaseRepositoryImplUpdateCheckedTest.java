package com.youyu.framework.datasource.mybatis;

import com.youyu.common.exception.GenericErrorCode;
import com.baomidou.mybatisplus.annotation.Version;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import lombok.Data;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;

import java.io.Serial;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * {@link BaseRepositoryImpl#updateChecked} 单元测试
 * <p>
 * 锁住「并发冲突必须让调用方看见」这条：影响行数为 0 时抛 {@link BusinessFaultException}，
 * 业务码固定 409001；影响行数为 1 时静默通过。全部 Mock Mapper，不连数据库。
 */
class BaseRepositoryImplUpdateCheckedTest {

    private final VersionedMapper mapper = mock(VersionedMapper.class);
    private final TestRepository repository = new TestRepository();
    private final MessageSource messageSource = mock(MessageSource.class);

    @BeforeEach
    void setUp() {
        repository.setBaseDao(mapper);
        when(messageSource.getMessage(anyString(), any(), any(Locale.class))).thenReturn("冲突");
        I18N.messageSource = messageSource;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
    }

    @Test
    void updateChecked_shouldThrowConflictWithCodeWhenNoRowUpdated() {
        VersionedDO entity = entity();
        when(mapper.updateById(any(VersionedDO.class))).thenReturn(0);

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> repository.updateChecked(entity));

        assertEquals(GenericErrorCode.CONFLICT.code(), ex.spec().code(), "业务码必须是 409001，前端据此提示刷新");
        // 异常里存的是 key 不是译文：文案由 GlobalExceptionHandler 在出口解析，日志因此可聚合
        assertEquals(BaseI18nKey.COMMON_CONCURRENT_CONFLICT, ex.getMessage());
    }

    @Test
    void updateChecked_shouldPassWhenOneRowUpdated() {
        VersionedDO entity = entity();
        when(mapper.updateById(any(VersionedDO.class))).thenReturn(1);

        assertDoesNotThrow(() -> repository.updateChecked(entity));
        verify(mapper).updateById(entity);
    }

    private static VersionedDO entity() {
        VersionedDO entity = new VersionedDO();
        entity.setId(1L);
        entity.setVersion(3);
        entity.setName("商品");
        return entity;
    }

    // ==================== 测试夹具 ====================

    interface VersionedMapper extends BaseDao<VersionedDO> {
    }

    static class TestRepository extends BaseRepositoryImpl<VersionedDO, VersionedMapper, Long> {
    }

    @Data
    static class VersionedDO implements Bean<Long> {

        @Serial
        private static final long serialVersionUID = 1L;

        private Long id;

        @Version
        private Integer version;

        private String name;
    }
}
