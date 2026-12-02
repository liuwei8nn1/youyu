package com.youyu.user.application.dto;

import lombok.Data;

/**
 * 岗位列表查询条件（Web 入参）。
 */
@Data
public class PostQueryRequest {

    /** 关键字：岗位编码 / 名称 */
    private String keyword;

    /** 状态 */
    private Integer status;

    /** 按商户筛选；仅平台员工有效 */
    private Long merchantId;

    /** 只看平台岗位；仅平台员工有效 */
    private Boolean platformOnly;
}
