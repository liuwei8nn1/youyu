package com.youyu.product.domain.model;

import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;

import java.math.BigDecimal;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link Product} 删除态守卫
 * <p>
 * 商品删除只是把 {@code status} 改成 -1，行还在。没有这道守卫时，
 * 调一次上架接口就能把「已删除」救回「已上架」，绕过删除时做的未完成订单校验。
 */
class ProductTest {

    private final MessageSource messageSource = mock(MessageSource.class);

    @BeforeEach
    void setUp() {
        when(messageSource.getMessage(anyString(), any(), any(Locale.class))).thenReturn("商品已删除");
        I18N.messageSource = messageSource;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
    }

    private static Product deletedProduct() {
        // status = -1 即 markAsDeleted 的结果
        return Product.restore(1L, 1L, "已删除商品", null, new BigDecimal("9.90"),
                10L, -1, false, null, null, 3);
    }

    @Test
    @DisplayName("已删除的商品不能被上架")
    void putOnShelfRejectsDeletedProduct() {
        Product product = deletedProduct();

        DomainException ex = assertThrows(DomainException.class, product::putOnShelf);

        assertEquals("商品已删除", ex.getMessage());
        assertEquals(-1, product.getStatus(), "拒绝之后状态不能被改掉");
    }

    @Test
    @DisplayName("已删除的商品不能被下架")
    void takeOffShelfRejectsDeletedProduct() {
        Product product = deletedProduct();

        DomainException ex = assertThrows(DomainException.class, product::takeOffShelf);

        assertEquals("商品已删除", ex.getMessage());
        assertEquals(-1, product.getStatus());
    }

    @Test
    @DisplayName("正常商品仍可正常上下架")
    void normalProductStillWorks() {
        Product product = Product.create("正常商品", null, new BigDecimal("9.90"), 10L);

        product.takeOffShelf();
        assertEquals(0, product.getStatus());

        product.putOnShelf();
        assertEquals(1, product.getStatus());
    }
}
