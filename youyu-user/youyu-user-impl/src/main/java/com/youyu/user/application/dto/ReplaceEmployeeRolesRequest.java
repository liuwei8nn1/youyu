package com.youyu.user.application.dto;

import lombok.Data;

import java.util.List;

/**
 * 替换员工角色请求
 * <p>
 * 传全量目标角色，auth 侧按差集做增删；空列表表示清空。
 */
@Data
public class ReplaceEmployeeRolesRequest {

    private List<Long> roleIds;
}
