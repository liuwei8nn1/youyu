package com.youyu.product.infrastructure.persistence.repository;

import com.youyu.common.exception.GenericErrorCode;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.product.domain.model.Product;
import com.youyu.product.infrastructure.persistence.entity.ProductDO;
import com.youyu.product.infrastructure.persistence.mapper.ProductMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.MessageSource;

import java.math.BigDecimal;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ProductRepositoryImpl} 并发相关单元测试
 * <p>
 * 锁住两条不变量：
 * <ol>
 *     <li>商品信息更新<b>只写展示列</b>，绝不回写 {@code stock}——否则运营改个商品名
 *         就会把并发下单刚扣掉的库存恢复成读取时的旧值（少卖，且查不出来）；</li>
 *     <li>状态变更必须带「原状态」条件，0 行即代表别人刚改过状态。</li>
 * </ol>
 * 全部 Mock Mapper，不连数据库。
 */
class ProductRepositoryImplTest {

    private final ProductMapper mapper = mock(ProductMapper.class);
    private final ProductRepositoryImpl repository = new ProductRepositoryImpl();
    private final MessageSource messageSource = mock(MessageSource.class);

    @BeforeEach
    void setUp() {
        repository.setBaseDao(mapper);
        // 文案在构造异常时渲染：走四参 getMessage(code, args, defaultMessage, locale)
        when(messageSource.getMessage(anyString(), any(), anyString(), any(Locale.class))).thenReturn("冲突");
        I18N.messageSource = messageSource;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
    }

    @Test
    void updateInfo_shouldNotWriteStock() {
        when(mapper.updateById(any(ProductDO.class))).thenReturn(1);

        repository.updateInfo(product(), 7);

        ProductDO patch = capturedPatch();
        assertNull(patch.getStock(), "信息更新绝不能回写 stock：库存由 deductStock 的原子 SQL 维护");
        assertEquals(9L, patch.getId());
        assertEquals("新商品名", patch.getProductName());
        assertEquals(new BigDecimal("19.90"), patch.getPrice());
        assertEquals(7, patch.getVersion());
    }

    @Test
    void updateInfo_shouldUseClientVersionWhenProvided() {
        when(mapper.updateById(any(ProductDO.class))).thenReturn(1);

        // 前端表单打开时看到的是版本 3，中间别人改过一次（库里已是 7）
        repository.updateInfo(product(), 3);

        assertEquals(3, capturedPatch().getVersion(), "必须用前端回传的版本号，否则挡不住跨请求的丢更新");
    }

    @Test
    void updateInfo_shouldThrowConflictWhenVersionMismatch() {
        when(mapper.updateById(any(ProductDO.class))).thenReturn(0);

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> repository.updateInfo(product(), 3));

        assertEquals(GenericErrorCode.CONFLICT.code(), ex.spec().code());
    }

    @Test
    void changeStatus_shouldGuardOnCurrentStatus() {
        when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(1);

        assertTrue(repository.changeStatus(9L, 1, 0));

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<UpdateWrapper<ProductDO>> captor = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(mapper).update(isNull(), captor.capture());
        String where = captor.getValue().getSqlSegment();
        assertTrue(where.contains("id ="), "应按主键定位，实际 WHERE: " + where);
        assertTrue(where.contains("status ="), "缺少原状态条件就无法发现并发改状态，实际 WHERE: " + where);
    }

    @Test
    void changeStatus_shouldReturnFalseWhenNoRowMatched() {
        when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(0);

        assertFalse(repository.changeStatus(9L, 1, 0));
    }

    private ProductDO capturedPatch() {
        ArgumentCaptor<ProductDO> captor = ArgumentCaptor.forClass(ProductDO.class);
        verify(mapper).updateById(captor.capture());
        return captor.getValue();
    }

    private static Product product() {
        return Product.restore(
                9L, 100L, "新商品名", "描述", new BigDecimal("19.90"),
                500L, 1, false, null, null, 7);
    }
}
