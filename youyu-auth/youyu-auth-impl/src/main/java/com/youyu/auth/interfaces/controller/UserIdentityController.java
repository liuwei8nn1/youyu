package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
@RequiredArgsConstructor
public class UserIdentityController {

    private final UserIdentityApplicationService userIdentityApplicationService;

    /**
     * 修改密码
     *
     * @param identityId  身份ID
     * @param userType    用户类型
     * @param oldPassword 原密码
     * @param newPassword 新密码
     * @return 操作结果
     */
    @PutMapping("/changePassword")
    public Result<Void> changePassword(@RequestParam Long identityId,
                                       @RequestParam Integer userType,
                                       @RequestParam String oldPassword,
                                       @RequestParam String newPassword) {
        userIdentityApplicationService.changePassword(identityId, oldPassword, newPassword);
        return Result.success();
    }
}
