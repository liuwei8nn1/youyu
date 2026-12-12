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
 * 部门数据对象
 * <p>平台部门与商户部门同表，用 merchantId 区分（0 = 平台部门）
 */
@Data
@TableName("yy_sys_dept")
public class DeptDO implements Bean<Long>, MerchantScoped, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 部门ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属商户ID（0 = 平台部门） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    /** 父部门ID */
    private Long parentId;

    /** 部门名称 */
    private String deptName;

    /** 部门编码 */
    private String deptCode;

    /** 负责人 */
    private String leader;

    /** 联系电话 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 排序号 */
    private Integer sortOrder;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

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

    public static final String ID = "id";
    public static final String PARENT_ID = "parent_id";
    public static final String DEPT_CODE = "dept_code";
    public static final String SORT_ORDER = "sort_order";
}
