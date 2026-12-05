package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 部门VO
 * <p>
 * 主键类字段统一用 {@code Long}，与 {@code EmployeeVO} 保持一致。
 */
@Data
@Schema(description = "部门VO")
public class DeptVO {
    @Schema(description = "部门ID")
    private Long id;

    /**
     * 所属商户ID
     * <p>0 表示平台部门
     */
    private Long merchantId;
    @Schema(description = "上级部门ID")
    private Long parentId;
    @Schema(description = "部门名称")
    private String deptName;
    @Schema(description = "部门编码")
    private String deptCode;
    @Schema(description = "负责人")
    private String leader;
    @Schema(description = "联系电话")
    private String phone;
    @Schema(description = "联系邮箱")
    private String email;
    @Schema(description = "排序值")
    private Integer sortOrder;
    /**
     * 启用状态（0-禁用 1-启用）
     *
     * @see com.youyu.common.enums.EnableStatus
     */
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    @Schema(description = "子部门列表")
    private List<DeptVO> children;
}
