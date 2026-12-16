package com.youyu.product.domain.model;

import com.youyu.product.api.constant.ProductI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link Product} 删除态守卫
 * <p>
 * 商品删除只是把 {@code status} 改成 -1，行还在。没有这道守卫时，
 * 调一次上架接口就能把「已删除」救回「已上架」，绕过删除时做的未完成订单校验。
 */
class ProductTest {

    private static Product deletedProduct() {
        // status = -1 即 markAsDeleted 的结果
        return Product.restore(1L, 1L, "已删除商品", null, new BigDecimal("9.90"),
                10L, -1, false, null, null, 3);
    }

    @Test
    @DisplayName("已删除的商品不能被上架")
    void putOnShelfRejectsDeletedProduct() {
        Product product = deletedProduct();

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, product::putOnShelf);

        assertEquals(ProductI18nKey.PRODUCT_DELETED, ex.getMessage(), "未装 MessageSource 时，抛出时解析结果就是 key");
        assertEquals(-1, product.getStatus(), "拒绝之后状态不能被改掉");
    }

    @Test
    @DisplayName("已删除的商品不能被下架")
    void takeOffShelfRejectsDeletedProduct() {
        Product product = deletedProduct();

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, product::takeOffShelf);

        assertEquals(ProductI18nKey.PRODUCT_DELETED, ex.getMessage(), "未装 MessageSource 时，抛出时解析结果就是 key");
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
