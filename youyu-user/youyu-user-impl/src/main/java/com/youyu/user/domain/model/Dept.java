package com.youyu.user.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.user.constant.UserI18nKey;
import com.youyu.user.domain.command.CreateDeptCmd;
import com.youyu.user.domain.command.UpdateDeptCmd;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 部门领域模型
 * <p>
 * 平台部门与商户部门统一存放于本表，用 {@link #merchantId} 区分：
 * <ul>
 *   <li>{@code merchantId == 0} 平台部门</li>
 *   <li>{@code merchantId} 为正整数时是商户内部的部门，部门树在商户内自成体系</li>
 * </ul>
 */
@Getter
@Setter
public class Dept extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 所属商户ID
     * <p>null 表示平台部门；非 null 表示该商户的部门
     */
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

    /** 创建人 */
    private Long createBy;

    /** 更新人 */
    private Long updateBy;

    /** 子部门列表 */
    private List<Dept> children = new ArrayList<>();

    /** 创建部门 */
    public static Dept create(Long merchantId, CreateDeptCmd cmd) {
        if (cmd.deptName() == null || cmd.deptName().trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.DEPT_NAME_REQUIRED));
        }
        if (cmd.deptCode() == null || cmd.deptCode().trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.DEPT_CODE_REQUIRED));
        }

        Dept dept = new Dept();
        dept.merchantId = merchantId;
        dept.parentId = cmd.parentId() != null ? cmd.parentId() : 0L;
        dept.deptName = cmd.deptName();
        dept.deptCode = cmd.deptCode().trim();
        dept.leader = cmd.leader();
        dept.phone = cmd.phone();
        dept.email = cmd.email();
        dept.sortOrder = cmd.sortOrder() != null ? cmd.sortOrder() : 0;
        dept.status = 1; // 默认启用
        dept.initTime(LocalDateTime.now());
        return dept;
    }

    /**
     * 是否平台部门
     */
    public boolean isPlatformDept() {
        return merchantId != null && merchantId == 0L;
    }

    /**
     * 添加子部门
     */
    public void addChild(Dept child) {
        if (this.children == null) {
            this.children = new ArrayList<>();
        }
        this.children.add(child);
    }

    /**
     * 更新部门信息
     */
    public void updateInfo(UpdateDeptCmd cmd) {
        if (cmd.deptName() != null && !cmd.deptName().trim().isEmpty()) {
            this.deptName = cmd.deptName();
        }
        // 编码必填：空串按"不修改"处理，避免把非空列写成空
        if (cmd.deptCode() != null && !cmd.deptCode().trim().isEmpty()) {
            this.deptCode = cmd.deptCode().trim();
        }
        this.leader = cmd.leader();
        this.phone = cmd.phone();
        this.email = cmd.email();
        if (cmd.sortOrder() != null) {
            this.sortOrder = cmd.sortOrder();
        }
        if (cmd.status() != null) {
            this.status = cmd.status();
        }
    }
}
