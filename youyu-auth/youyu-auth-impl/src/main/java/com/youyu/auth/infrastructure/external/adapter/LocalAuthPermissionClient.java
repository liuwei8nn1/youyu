package com.youyu.auth.infrastructure.external.adapter;

import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.application.service.RolePermissionApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * auth-service 内部的 {@link AuthFeignClient} 进程内实现。
 * <p>
 * 目的：让 auth-service 自己的 {@code @Permission} 鉴权<b>不走 HTTP 调自己</b>。
 * 背景与取舍见 {@link AuthLocalFeignClientConfig}。
 * <p>
 * <b>返回语义必须与 HTTP 版一致</b>：{@code AuthServiceClient} 判
 * {@code result != null && result.isSuccess() && result.getData() != null}，
 * 任何「非成功结果」都会导致权限判否（fail closed）。
 * 所以这里即使返回空列表也要包成 {@link Result#success}，
 * 只有领域层真抛异常时才让异常向上冒泡（fail closed）。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RequiredArgsConstructor
public class LocalAuthPermissionClient implements AuthFeignClient {

    private final RolePermissionApplicationService rolePermissionService;

    @Override
    public Result<List<String>> getUserPermissions(Long userId, Integer userType) {
        // debug 而非 info：鉴权是每请求都走的热路径，打 info 会把日志刷爆
        log.debug("本地查询权限码（进程内，不走 HTTP）: userId={}, userType={}", userId, userType);
        return Result.success(rolePermissionService.getUserPermissions(userId, userType));
    }
}
