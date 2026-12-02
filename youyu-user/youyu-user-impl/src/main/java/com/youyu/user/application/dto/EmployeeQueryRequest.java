package com.youyu.user.application.dto;

import lombok.Data;

/**
 * 员工列表查询条件（Web 入参）。
 */
@Data
public class EmployeeQueryRequest {

    /** 关键字：用户名 / 手机号 / 邮箱 */
    private String keyword;

    /** 部门 ID */
    private Long deptId;

    /** 岗位 ID */
    private Long postId;

    /** 状态 */
    private Integer status;
}
