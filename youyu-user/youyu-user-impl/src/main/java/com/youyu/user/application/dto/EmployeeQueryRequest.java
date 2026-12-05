package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 员工列表查询条件（Web 入参）。
 */
@Data
@Schema(description = "员工列表查询条件（Web 入参）")
public class EmployeeQueryRequest {

    /** 关键字：用户名 / 手机号 / 邮箱 */
    @Schema(description = "搜索关键字")
    private String keyword;

    /** 部门 ID */
    @Schema(description = "部门ID")
    private Long deptId;

    /** 岗位 ID */
    @Schema(description = "岗位ID")
    private Long postId;

    /** 状态 */
    @Schema(description = "状态")
    private Integer status;
}
