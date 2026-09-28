package com.youyu.auth.interfaces.controller;

import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户身份对外接口
 * <p>
 * 本类承载<b>登录用户自己</b>能调用的身份操作。与
 * {@link com.youyu.auth.interfaces.controller.internal.AuthIdentityInternalController}
 * 的分工：
 * <ul>
 *   <li>「创建身份」是服务间编排动作（注册流程要跨服务建账号），只能内部调用
 *       → 放 {@code /internal/auth/user/createIdentity}，对公网 404</li>
 *   <li>「修改密码」是终端用户本人的自助操作，必须能从公网访问
 *       → 留在 {@code /user/changePassword}，由网关 {@code auth-protected}
 *       路由（LOGIN 级）保护</li>
 * </ul>
 * 两者曾经同在 {@code /user} 下，本次拆分后<b>本类的对外路径与拆分前完全一致</b>，
 * 前端无需改动。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RestController
@RequestMapping("/user")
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
