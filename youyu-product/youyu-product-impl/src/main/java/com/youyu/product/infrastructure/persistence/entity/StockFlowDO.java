package com.youyu.product.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 库存流水数据对象
 * <p>随商品归属商户
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_stock_flow")
public class StockFlowDO extends LogicDeleteBaseDO implements MerchantScoped {

    /** 所属商户ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    private Long productId;
    private Long beforeStock;
    private Integer changeQuantity;
    private String flowType;
    private String orderNo;

    /** 回补时间（毫秒，0-未回补：这笔变动仍生效） */
    private Long revertTime;

    private String remark;
    private String operator;

    // ==================== 字段常量定义 ====================
    public static final String MERCHANT_ID = "merchant_id";
    public static final String PRODUCT_ID = "product_id";
    public static final String BEFORE_STOCK = "before_stock";
    public static final String CHANGE_QUANTITY = "change_quantity";
    public static final String FLOW_TYPE = "flow_type";
    public static final String ORDER_NO = "order_no";
    public static final String REVERT_TIME = "revert_time";
    public static final String REMARK = "remark";
    public static final String OPERATOR = "operator";
}
