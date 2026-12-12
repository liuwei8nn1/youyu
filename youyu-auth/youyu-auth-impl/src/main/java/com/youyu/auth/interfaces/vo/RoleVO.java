package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RoleVO {
    @Schema(description = "角色ID")
    private Long id;
    @Schema(description = "角色编码")
    private String roleCode;
    @Schema(description = "角色名称")
    private String roleName;
    @Schema(description = "角色描述")
    private String description;
    /** 用户类型: 1-顾客, 2-员工 */
    @Schema(description = "用户类型: 1-顾客, 2-员工", allowableValues = {"0", "1", "2"})
    private Integer userType;
    /** 所属商户ID: 0-平台 */
    @Schema(description = "所属商户ID（0 = 平台）")
    private Long merchantId;
    /** 是否系统内置: 0-否, 1-是（内置角色禁删、禁改菜单） */
    @Schema(description = "是否系统内置（内置角色禁删、禁改菜单）")
    private Integer builtin;
    /** 数据权限: 1-全部, 2-本部门, 3-本部门及下级, 4-仅本人, 5-指定商户 */
    @Schema(description = "数据权限")
    private Integer dataScope;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
    @Schema(description = "排序值")
    private Integer sortOrder;
    /** 乐观锁版本号：改角色信息或保存菜单权限时原样带回 */
    @Schema(description = "乐观锁版本号（更新/授权时原样带回）")
    private Integer version;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
