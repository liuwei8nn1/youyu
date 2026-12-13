package com.youyu.product.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.product.api.constant.ProductI18nKey;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
public class PriceHistory implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private Long id;

    public void setId(Long id) {
        this.id = id;
    }

    /** 所属商户ID，随商品归属 */
    private Long merchantId;

    private Long productId;
    private BigDecimal oldPrice;
    private BigDecimal newPrice;
    private String changeReason;
    private String operator;
    private LocalDateTime createTime;

    public void setMerchantId(Long merchantId) {
        this.merchantId = merchantId;
    }

    public PriceHistory() {
    }

    public static PriceHistory create(Long merchantId, Long productId, BigDecimal oldPrice, BigDecimal newPrice,
                                       String changeReason, String operator) {
        PriceHistory history = new PriceHistory();
        history.merchantId = merchantId;
        history.productId = productId;
        history.oldPrice = oldPrice;
        history.newPrice = newPrice;
        history.changeReason = changeReason;
        history.operator = operator;
        history.createTime = LocalDateTime.now();
        return history;
    }

    public static PriceHistory restore(Long id, Long merchantId, Long productId, BigDecimal oldPrice,
                                        BigDecimal newPrice, String changeReason,
                                        String operator, LocalDateTime createTime) {
        PriceHistory history = new PriceHistory();
        history.id = id;
        history.merchantId = merchantId;
        history.productId = productId;
        history.oldPrice = oldPrice;
        history.newPrice = newPrice;
        history.changeReason = changeReason;
        history.operator = operator;
        history.createTime = createTime;
        return history;
    }

    public void validate() {
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRODUCT_ID_INVALID));
        }
        if (oldPrice == null) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRICE_OLD_REQUIRED));
        }
        if (newPrice == null) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRICE_NEW_REQUIRED));
        }
    }
}