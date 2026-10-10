package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class EmployeeVO {
    private String id;
    private String identityId;

    /**
     * 所属商户ID
     * <p>null 表示平台员工
     */
    private String merchantId;

    /** 是否商户主账号（主账号不可删除） */
    private Boolean owner;

    private String username;
    private String phone;
    private String email;
    private String deptId;
    private String position;
    private Integer status;
    private LocalDateTime hireDate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}