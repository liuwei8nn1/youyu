package com.youyu.user.domain.query;

/**
 * 岗位列表查询条件。
 */
public record PostQuery(String keyword, Integer status, Long merchantId, Boolean platformOnly) {
}
