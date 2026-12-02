package com.youyu.user.application.dto;

import lombok.Data;

/**
 * 用户列表查询条件（Web 入参）
 */
@Data
public class UserQueryRequest {

    /** 用户名 */
    private String username;

    /** 手机号 */
    private String phone;
}
