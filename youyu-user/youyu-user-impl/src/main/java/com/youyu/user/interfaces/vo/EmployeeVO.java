package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 员工VO
 * <p>
 * 主键类字段统一用 {@code Long}：前端 {@code types/index.ts} 按 {@code number} 契约消费，
 * 之前用 {@code String} 导致所有 {@code id} 比较与传参都要额外转换。
 */
@Data
public class EmployeeVO {
    private Long id;
    private Long identityId;

    /**
     * 所属商户ID
     * <p>null 表示平台员工
     */
    private Long merchantId;

    /** 是否商户主账号（主账号不可删除） */
    private Boolean owner;

    private String username;
    private String phone;
    private String email;
    private Long deptId;
    private Long postId;
    private Integer status;
    private LocalDateTime hireDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
