package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 员工VO
 * <p>
 * 主键类字段统一用 {@code Long}：前端 {@code types/index.ts} 按 {@code number} 契约消费，
 * 之前用 {@code String} 导致所有 {@code id} 比较与传参都要额外转换。
 */
@Data
@Schema(description = "员工VO")
public class EmployeeVO {
    @Schema(description = "员工ID")
    private Long id;
    @Schema(description = "登录身份ID")
    private Long identityId;

    /**
     * 所属商户ID
     * <p>0 表示平台员工
     */
    @Schema(description = "所属商户ID（0 = 平台员工）")
    private Long merchantId;

    /** 是否商户主账号（主账号不可删除） */
    @Schema(description = "是否主账号")
    private Boolean owner;

    @Schema(description = "登录用户名")
    private String username;
    @Schema(description = "手机号")
    private String phone;
    @Schema(description = "邮箱")
    private String email;
    @Schema(description = "部门ID")
    private Long deptId;
    @Schema(description = "岗位ID")
    private Long postId;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
    @Schema(description = "入职时间")
    private LocalDateTime hireDate;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
