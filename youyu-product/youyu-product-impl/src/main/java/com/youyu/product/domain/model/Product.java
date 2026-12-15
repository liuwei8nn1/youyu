package com.youyu.product.domain.model;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.product.api.constant.ProductI18nKey;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertParam;

@Getter
public class Product implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private Long id;

    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 所属商户ID
     * <p>一商品一商户（淘宝式模型），无品牌自营代卖
     */
    @Setter
    private Long merchantId;

    private String productName;
    private String description;
    private BigDecimal price;
    private Long stock;
    private Integer status;
    private Boolean seckill;
    private LocalDateTime seckillStartTime;
    private LocalDateTime seckillEndTime;

    /**
     * 乐观锁版本号（持久化层维护）
     * <p>只用于「编辑时数据是否已被他人改过」的判定，不参与任何业务规则。
     */
    private Integer version;

    public Product() {
    }

	public static Product create(String productName, String description, BigDecimal price, Long stock) {
        Product product = new Product();
        product.productName = productName;
        product.description = description;
        product.price = price;
        product.stock = stock;
        product.status = 1;
        product.seckill = false;
        return product;
    }

    public static Product createSeckillProduct(String productName, String description,
                                               BigDecimal price, Long stock,
                                               LocalDateTime startTime, LocalDateTime endTime) {
        Product product = new Product();
        product.productName = productName;
        product.description = description;
        product.price = price;
        product.stock = stock;
        product.status = 1;
        product.seckill = true;
        product.seckillStartTime = startTime;
        product.seckillEndTime = endTime;
        return product;
    }

    public static Product restore(Long id, Long merchantId, String productName, String description,
                                  BigDecimal price, Long stock, Integer status,
                                  Boolean seckill, LocalDateTime seckillStartTime,
                                  LocalDateTime seckillEndTime, Integer version) {
        Product product = new Product();
        product.id = id;
        product.merchantId = merchantId;
        product.productName = productName;
        product.description = description;
        product.price = price;
        product.stock = stock;
        product.status = status;
        product.seckill = seckill != null ? seckill : false;
        product.seckillStartTime = seckillStartTime;
        product.seckillEndTime = seckillEndTime;
        product.version = version;
        return product;
    }

    public void validate() {
        AssertParam.assertTrue(productName != null && !productName.trim().isEmpty(), ProductI18nKey.PRODUCT_NAME_REQUIRED);
        AssertParam.assertTrue(price != null && price.compareTo(BigDecimal.ZERO) > 0, ProductI18nKey.PRODUCT_PRICE_POSITIVE);
        AssertParam.assertTrue(stock != null && stock >= 0, ProductI18nKey.PRODUCT_STOCK_NON_NEGATIVE);
    }

    public boolean isStockSufficient(Integer quantity) {
        return stock != null && stock >= quantity;
    }

    public boolean isInSeckillPeriod() {
        if (!Boolean.TRUE.equals(seckill)) {
            return false;
        }
        if (seckillStartTime == null || seckillEndTime == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        return !now.isBefore(seckillStartTime) && !now.isAfter(seckillEndTime);
    }

    public void putOnShelf() {
        // 已删除的商品不能再上架：删除只把 status 改成 -1，它仍然是同一条行，
        // 不挡的话「删掉的商品」能被上架接口直接救回来，绕过删除时的未完成订单校验
        if (isDeleted()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_DELETED);
        }
        if (this.status != null && this.status == 1) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_ALREADY_ON_SHELF);
        }
        this.status = 1;
    }

    public void takeOffShelf() {
        if (isDeleted()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_DELETED);
        }
        if (this.status != null && this.status == 0) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_ALREADY_OFF_SHELF);
        }
        this.status = 0;
    }

    public void updateInfo(String productName, String description, BigDecimal price) {
        if (productName != null && !productName.trim().isEmpty()) {
            this.productName = productName;
        }
        if (description != null) {
            this.description = description;
        }
        if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
            this.price = price;
        }
        validate();
    }

    public void markAsDeleted() {
        this.status = -1;
    }

    public boolean isDeleted() {
        return this.status != null && this.status == -1;
    }

    public boolean isOnShelf() {
        return this.status != null && this.status == 1;
    }
}