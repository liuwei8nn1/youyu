package com.youyu.user.api.dto;

import java.util.List;

/**
 * 员工账号创建事件（user → auth）
 * <p>
 * user 服务落库 {@code yy_employee} 后发出，auth 消费后建 {@code yy_user_identity}。
 * <p>
 * <b>密码传的是 BCrypt 密文</b>：明文会随 Stream 条目一直留在 Redis 里（XACK 不删条目），
 * 所以由 user 侧先 {@code PasswordUtil.encode}，auth 侧直接落库、不再二次加密。
 * <p>
 * {@code roleIds} 对 auth 无意义，仅由 auth 原样回传——角色分配在 user 侧（它才知道商户边界），
 * 而 user 侧除员工行外没有存放「创建时勾了哪些角色」的地方。
 *
 * @param employeeId   已落库的 {@code yy_employee.id}，同时作为 {@code yy_user_identity.user_id}
 * @param username     登录名
 * @param passwordHash BCrypt 密文
 * @param enabled      初始是否启用
 * @param roleIds      初始角色，auth 不解释、只透传
 * @param merchantId   员工所属商户ID（0=平台）；auth 落库后用做主账号/角色归属校验
 */
public record EmployeeAccountCreateMessage(
        Long employeeId,
        String username,
        String passwordHash,
        Boolean enabled,
        List<Long> roleIds,
        Long merchantId) {

    public static final String TOPIC = "user_employee_account_create";
}
