package com.youyu.product.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品数据对象
 * <p>一商品一商户（淘宝式模型），无品牌自营代卖
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_product")
public class ProductDO extends LogicDeleteBaseDO implements MerchantScoped {

    /** 所属商户ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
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
     * 乐观锁版本号
     * <p>
     * 只拦「人 vs 人」的整表单编辑：库存由 {@code deductStock} 的原子 SQL 维护，不推版本号，
     * 所以它挡不住库存覆盖——那类问题靠「信息更新不写 stock 列」解决，不靠版本号。
     */
    @Version
    @TableField(fill = FieldFill.INSERT)
    private Integer version;

    // ==================== 字段常量定义 ====================
    public static final String MERCHANT_ID = "merchant_id";
    public static final String PRODUCT_NAME = "product_name";
    public static final String DESCRIPTION = "description";
    public static final String PRICE = "price";
    public static final String STOCK = "stock";
    public static final String STATUS = "status";
    public static final String SECKILL = "seckill";
    public static final String SECKILL_START_TIME = "seckill_start_time";
    public static final String SECKILL_END_TIME = "seckill_end_time";
    public static final String VERSION = "version";
}