package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.ChangePasswordRequest;
import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.common.context.UserInfo;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户身份对外接口：只放登录用户本人的自助操作（改密码）
 * <p>
 * 「创建身份」是服务间编排动作，放
 * {@code AuthIdentityInternalController}（{@code /internal/auth/user/createIdentity}）。
 * <p>
 * <b>这是「强制改密」白名单里的接口</b>：初始密码未改的账号被网关全局拦住时，
 * 只有它能通过，所以它必须只依赖登录态、不依赖任何业务权限码。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@Tag(name = "用户身份自助", description = "登录用户本人的自助操作（改密码）")
@RestController
@RequestMapping("/user")
@Permission(Permission.LOGIN)
public class UserIdentityController {

    @Resource
    private UserIdentityApplicationService userIdentityApplicationService;

    /**
     * 修改自己的密码
     * <p>
     * 身份取自登录态（JWT 的 sid），不接受请求体传 identityId。
     * 改密成功后「必须先改密」标记被清除，但当前 Token 仍然带着旧标记，
     * 所以前端改密成功后会引导重新登录一次换取新 Token。
     */
    @Operation(summary = "修改自己的密码")
    @PostMapping("/changePassword")
    public Result<Void> changePassword(ProxyRequest q, @Valid @RequestBody ChangePasswordRequest request) {
        UserInfo userInfo = q.getUserInfo();
        userIdentityApplicationService.changePassword(
                userInfo.getSid(), request.getOldPassword(), request.getNewPassword());
        return Result.success();
    }
}
