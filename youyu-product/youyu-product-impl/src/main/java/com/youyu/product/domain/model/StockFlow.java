package com.youyu.product.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.product.api.constant.ProductI18nKey;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
public class StockFlow implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private Long id;

    /** 流水类型：入库（下单回补、运营补货、创建商品） */
    public static final String FLOW_IN = "IN";

    /** 流水类型：出库（下单扣减、运营调减） */
    public static final String FLOW_OUT = "OUT";

    public void setId(Long id) {
        this.id = id;
    }

    /** 所属商户ID，随商品归属 */
    private Long merchantId;

    private Long productId;
    private Long beforeStock;
    private Integer changeQuantity;
    private String flowType;
    private String orderNo;

    /**
     * 回补时间（毫秒，0 表示未回补、这笔变动仍然生效）
     * <p>
     * 同时承担「这笔订单是否还占着库存」的幂等职责：一单生效中的出库流水只允许一条
     * （唯一键 {@code order_no + flow_type + revert_time} 保证），回补时置上时间戳，
     * 同一订单再来扣减就能正常插新行。
     * <p>
     * <b>对账口径</b>：取消/回补过的行金额仍是负数，{@code sum(change_quantity)} 必须带
     * {@code revert_time = 0} 过滤，否则与库存对不上。
     */
    private Long revertTime;

    private String remark;
    private String operator;
    private LocalDateTime createTime;

    public void setMerchantId(Long merchantId) {
        this.merchantId = merchantId;
    }

    public StockFlow() {
    }

    public static StockFlow create(Long merchantId, Long productId, Long beforeStock, Integer changeQuantity,
                                    String flowType, String orderNo, String remark, String operator) {
        StockFlow flow = new StockFlow();
        flow.merchantId = merchantId;
        flow.productId = productId;
        flow.beforeStock = beforeStock;
        flow.changeQuantity = changeQuantity;
        flow.flowType = flowType;
        flow.orderNo = orderNo;
        flow.revertTime = 0L;
        flow.remark = remark;
        flow.operator = operator;
        flow.createTime = LocalDateTime.now();
        return flow;
    }

    public static StockFlow restore(Long id, Long merchantId, Long productId, Long beforeStock,
                                     Integer changeQuantity, String flowType, String orderNo, Long revertTime,
                                     String remark, String operator, LocalDateTime createTime) {
        StockFlow flow = new StockFlow();
        flow.id = id;
        flow.merchantId = merchantId;
        flow.productId = productId;
        flow.beforeStock = beforeStock;
        flow.changeQuantity = changeQuantity;
        flow.flowType = flowType;
        flow.orderNo = orderNo;
        flow.revertTime = revertTime == null ? 0L : revertTime;
        flow.remark = remark;
        flow.operator = operator;
        flow.createTime = createTime;
        return flow;
    }

    public void validate() {
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.PRODUCT_ID_INVALID));
        }
        if (changeQuantity == null || changeQuantity == 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.STOCK_FLOW_CHANGE_NON_ZERO));
        }
    }
}