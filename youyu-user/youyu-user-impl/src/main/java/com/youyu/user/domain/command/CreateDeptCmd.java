package com.youyu.user.domain.command;

/**
 * 创建部门参数。
 */
public record CreateDeptCmd(Long parentId,
                            String deptName,
                            String deptCode,
                            String leader,
                            String phone,
                            String email,
                            Integer sortOrder) {
}
