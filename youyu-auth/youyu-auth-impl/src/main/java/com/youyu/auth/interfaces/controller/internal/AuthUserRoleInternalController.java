package com.youyu.auth.interfaces.controller.internal;

import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.dto.ReplaceUserRolesRequest;
import com.youyu.auth.application.service.UserRoleApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户-角色内部接口（服务间调用专用）
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/user-role")
public class AuthUserRoleInternalController implements AuthUserRoleFeignClient {

    @Resource
    private UserRoleApplicationService userRoleApplicationService;

    @Override
    public Result<Void> replaceRoles(@RequestBody ReplaceUserRolesRequest request) {
        log.info("内部调用替换用户角色，identityId: {}, roleIds: {}",
                request.getIdentityId(), request.getRoleIds());
        userRoleApplicationService.replaceRoles(request.getIdentityId(), request.getRoleIds());
        return Result.success();
    }

    @Override
    public Result<List<Long>> getRoleIds(@RequestParam("identityId") Long identityId) {
        return Result.success(userRoleApplicationService.getUserRoleIds(identityId));
    }
}
