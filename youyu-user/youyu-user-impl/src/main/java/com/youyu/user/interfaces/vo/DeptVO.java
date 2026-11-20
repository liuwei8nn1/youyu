package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 部门VO
 * <p>
 * 主键类字段统一用 {@code Long}，与 {@code EmployeeVO} 保持一致。
 */
@Data
public class DeptVO {
    private Long id;

    /**
     * 所属商户ID
     * <p>null 表示平台部门
     */
    private Long merchantId;

    private Long parentId;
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
