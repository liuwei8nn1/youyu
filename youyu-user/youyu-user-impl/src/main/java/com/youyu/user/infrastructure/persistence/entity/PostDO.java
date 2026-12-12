package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.Bean;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 岗位数据对象
 * <p>平台岗位与商户岗位同表，用 merchantId 区分（0 = 平台岗位）
 */
@Data
@TableName("yy_sys_post")
public class PostDO implements Bean<Long>, MerchantScoped, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 岗位ID */
    @TableId(type = IdType.AUTO)
    private Long id;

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

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 创建人 */
    private Long createBy;

    /** 更新人 */
    private Long updateBy;

    /** 逻辑删除时间戳（0=未删除） */
    @TableLogic(value = "0", delval = "unix_timestamp()")
    private Long deleteTime;

    public static final String POST_CODE = "post_code";
    public static final String POST_NAME = "post_name";
    public static final String SORT_ORDER = "sort_order";
    public static final String STATUS = "status";
}
