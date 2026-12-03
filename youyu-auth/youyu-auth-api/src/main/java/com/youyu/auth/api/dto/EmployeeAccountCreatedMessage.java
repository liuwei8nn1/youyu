package com.youyu.auth.api.dto;

import java.util.List;

/**
 * 员工账号创建完成事件（auth → user）
 * <p>
 * auth 建好 {@code yy_user_identity} 后回传，user 消费后回填 {@code yy_employee.identity_id}、
 * 建 {@code yy_user_profile}、分配初始角色。
 * <p>
 * 回执必须走这条反向事件：{@code yy_user_profile.identity_id} 是 NOT NULL，
 * user 服务在拿到 identityId 之前没法建资料，所以「不回写、按需反查」在这里走不通。
 *
 * @param employeeId {@code yy_employee.id}
 * @param identityId 新建（或已存在）的 {@code yy_user_identity.id}
 * @param username   登录名，仅用于日志排查
 * @param roleIds    从创建事件透传回来的初始角色
 */
public record EmployeeAccountCreatedMessage(
        Long employeeId,
        Long identityId,
        String username,
        List<Long> roleIds) {

    public static final String TOPIC = "auth_employee_account_created";
}
