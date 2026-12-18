package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;

/**
 * 岗位数据对象
 * <p>平台岗位与商户岗位同表，用 merchantId 区分（0 = 平台岗位）
 */
@Getter
@Setter
@TableName("yy_sys_post")
public class PostDO extends LogicDeleteBaseDO implements MerchantScoped {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属商户ID（0 = 平台岗位） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    /** 岗位编码 */
    private String postCode;

    /** 岗位名称 */
    private String postName;

    /** 排序号 */
    private Integer sortOrder;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 备注 */
    private String remark;

    public static final String POST_CODE = "post_code";
    public static final String POST_NAME = "post_name";
    public static final String SORT_ORDER = "sort_order";
    public static final String STATUS = "status";
}
