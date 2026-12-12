package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.*;

import java.io.Serial;

/**
 * 商户数据对象
 */
@Getter
@Setter
@TableName("yy_merchant")
public class MerchantDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 商户名称（店铺名） */
    private String merchantName;

    /** 商户编码（唯一） */
    private String merchantCode;

    /** 店铺Logo URL */
    private String logo;

    /** 店铺横幅 URL */
    private String banner;

    /** 店铺简介 */
    private String description;

    /** 联系人 */
    private String contactName;

    /** 联系电话 */
    private String contactPhone;

    /** 状态: 0-停业, 1-营业 */
    private Integer status;

    /**
     * 乐观锁版本号
     * <p>只拦「两个管理员同时编辑同一商户资料」；营业状态走单独的 set 语句，不参与整表单回写。
     */
    @Version
    @TableField(fill = FieldFill.INSERT)
    private Integer version;

    public static final String ID = "id";
    public static final String MERCHANT_NAME = "merchant_name";
    public static final String MERCHANT_CODE = "merchant_code";
    public static final String STATUS = "status";
    public static final String VERSION = "version";
}
