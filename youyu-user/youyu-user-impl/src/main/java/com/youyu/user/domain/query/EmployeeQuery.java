package com.youyu.user.domain.query;

/**
 * 员工列表查询条件。
 */
public record EmployeeQuery(String keyword, Long deptId, Long postId, Integer status) {
}
