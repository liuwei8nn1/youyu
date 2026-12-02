package com.youyu.user.domain.command;

/**
 * 更新部门参数。
 */
public record UpdateDeptCmd(Long deptId,
                            String deptName,
                            String deptCode,
                            String leader,
                            String phone,
                            String email,
                            Integer sortOrder,
                            Integer status) {
}
