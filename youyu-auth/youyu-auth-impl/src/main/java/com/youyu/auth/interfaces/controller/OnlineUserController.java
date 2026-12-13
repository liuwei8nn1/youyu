package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.KickOnlineUserRequest;
import com.youyu.auth.application.service.OnlineUserService;
import com.youyu.auth.interfaces.vo.OnlineUserVO;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 在线用户（管理端）
 * <p>
 * 与 {@code /sso/sessions} 的区别：那个查的是「我自己」的设备，只要登录就能用；
 * 这里查的是「全平台已登录设备」，并支持强制下线，因此仅平台员工可用。
 */
@Slf4j
@Tag(name = "在线用户", description = "全平台已登录设备查询与强制下线（平台员工专属）")
@RestController
@RequestMapping("/online")
public class OnlineUserController {

    @Resource
    private OnlineUserService onlineUserService;

    /**
     * 分页查询已登录设备
     *
     * @param keyword    用户名模糊匹配
     * @param clientType 终端筛选：细类 code（{@code WEB_PC}）或大类 code（{@code WEB}）
     */
    @Operation(summary = "分页查询已登录设备")
    @GetMapping("/list")
    @Permission(value = "online:view", userType = UserType.STAFF)
    public Result<Page<OnlineUserVO>> list(ProxyRequest q,
                                           @RequestParam(value = "keyword", required = false) String keyword,
                                           @RequestParam(value = "clientType", required = false) String clientType) {
        assertPlatformStaff(q.getUserInfo());
        Page<?> page = q.getPage();
        return Result.success(onlineUserService.list(page, keyword, clientType));
    }

    /**
     * 强制下线指定设备
     *
     * @param request 身份 / 用户类型 / 设备ID（都走请求体，遵循「POST 不把标识符放路径」的约定）
     */
    @Operation(summary = "强制下线指定设备")
    @PostMapping("kick")
    @Permission(value = "online:kick", userType = UserType.STAFF)
    public Result<Void> kick(ProxyRequest q, @Valid @RequestBody KickOnlineUserRequest request) {
        assertPlatformStaff(q.getUserInfo());
        onlineUserService.kick(request.getIdentityId(), request.getUserType(), request.getDeviceId());
        return Result.success();
    }

    private void assertPlatformStaff(UserInfo userInfo) {
        if (!userInfo.isPlatformStaff()) {
            throw new PermissionException(I18N.msg(AuthI18nKey.AUTH_ONLINE_USER_PLATFORM_ONLY));
        }
    }
}
