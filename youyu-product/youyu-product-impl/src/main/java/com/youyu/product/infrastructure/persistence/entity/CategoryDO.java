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
 * 分类数据对象
 * <p>分类可挂在平台（merchantId 为 0）作为全平台公共分类，也可挂在某个商户下作为店内分类
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_category")
public class CategoryDO extends LogicDeleteBaseDO implements MerchantScoped {

    /** 所属商户ID，0 表示平台公共分类 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    private String categoryName;
    private Long parentId;
    private Integer level;
    private Integer sortOrder;
    private Integer status;

    // ==================== 字段常量定义 ====================
    public static final String MERCHANT_ID = "merchant_id";
    public static final String CATEGORY_NAME = "category_name";
    public static final String PARENT_ID = "parent_id";
    public static final String LEVEL = "level";
    public static final String SORT_ORDER = "sort_order";
    public static final String STATUS = "status";
}
