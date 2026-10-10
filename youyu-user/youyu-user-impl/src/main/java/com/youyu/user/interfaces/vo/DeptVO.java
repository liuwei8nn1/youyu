package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class DeptVO {
    private String id;

    /**
     * 所属商户ID
     * <p>null 表示平台部门
     */
    private String merchantId;

    private String parentId;
    private String deptName;
    private String deptCode;
    private String leader;
    private String phone;
    private String email;
    private Integer sortOrder;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private List<DeptVO> children;
}