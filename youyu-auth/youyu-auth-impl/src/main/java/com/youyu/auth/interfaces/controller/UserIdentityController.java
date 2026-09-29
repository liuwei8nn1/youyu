package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.ChangePasswordRequest;
import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户身份对外接口：只放登录用户本人的自助操作（改密码）
 * <p>
 * 「创建身份」是服务间编排动作，放
 * {@code AuthIdentityInternalController}（{@code /internal/auth/user/createIdentity}）。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RestController
@RequestMapping("/user")
@Permission(Permission.LOGIN)
public class UserIdentityController {

    @Resource
    private UserIdentityApplicationService userIdentityApplicationService;

    @PutMapping("/changePassword")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userIdentityApplicationService.changePassword(request.getIdentityId(), request.getOldPassword(), request.getNewPassword());
        return Result.success();
    }
}