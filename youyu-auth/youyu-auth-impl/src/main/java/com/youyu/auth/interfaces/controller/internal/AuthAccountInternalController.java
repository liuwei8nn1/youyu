package com.youyu.auth.interfaces.controller.internal;

import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.dto.ResetIdentityPasswordRequest;
import com.youyu.auth.api.dto.UpdateIdentityStatusRequest;
import com.youyu.auth.application.service.AdminUserService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账号状态内部接口（服务间调用专用）
 * <p>
 * 路径前缀 {@code /internal/auth/identity}，网关 {@code NotInternal=} 谓词 +
 * {@code InternalPathBlockFilter} 双重兜底，外部不可达。
 * <p>
 * 为什么不对外暴露：这些接口只吃 {@code identityId}，无法判断调用者与目标是否同商户。
 * 商户归属校验必须发生在 user 服务（它持有 {@code yy_employee.merchant_id}）。
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/identity")
public class AuthAccountInternalController implements AuthAccountFeignClient {

    @Resource
    private AdminUserService adminUserService;

    @Override
    public Result<Void> updateStatus(@RequestBody UpdateIdentityStatusRequest request) {
        log.info("内部调用账号状态变更，identityId: {}, enabled: {}", request.getIdentityId(), request.getEnabled());
        if (Boolean.TRUE.equals(request.getEnabled())) {
            adminUserService.enableUser(request.getIdentityId());
        } else {
            adminUserService.disableUser(request.getIdentityId(), request.getReason());
        }
        return Result.success();
    }

    @Override
    public Result<Void> resetPassword(@RequestBody ResetIdentityPasswordRequest request) {
        log.info("内部调用重置密码，identityId: {}", request.getIdentityId());
        adminUserService.resetPassword(request.getIdentityId(), request.getNewPassword());
        return Result.success();
    }

    @Override
    public Result<Void> deleteIdentity(@RequestParam("identityId") Long identityId) {
        log.info("内部调用删除身份，identityId: {}", identityId);
        adminUserService.deleteIdentity(identityId);
        return Result.success();
    }
}
