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
 * 部门数据对象
 * <p>平台部门与商户部门同表，用 merchantId 区分（0 = 平台部门）
 */
@Getter
@Setter
@TableName("yy_sys_dept")
public class DeptDO extends LogicDeleteBaseDO implements MerchantScoped {

    @Serial
    private static final long serialVersionUID = 1L;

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

    public static final String ID = "id";
    public static final String PARENT_ID = "parent_id";
    public static final String DEPT_CODE = "dept_code";
    public static final String SORT_ORDER = "sort_order";
}
