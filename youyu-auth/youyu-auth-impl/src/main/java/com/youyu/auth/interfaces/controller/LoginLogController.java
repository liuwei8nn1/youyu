package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.LoginLogQueryRequest;
import com.youyu.auth.application.service.LoginLogService;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.interfaces.converter.LoginLogConverter;
import com.youyu.auth.interfaces.vo.LoginLogVO;
import com.youyu.common.context.UserType;
import com.youyu.common.context.UserInfo;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录日志查询（管理端）
 * <p>
 * 对外路径 {@code /api/auth/login-log/list}，网关剥掉 {@code /api/auth} 后命中本类。
 * <p>
 * <b>只对平台员工开放</b>：日志里是全平台账号的登录记录，
 * 商户员工即便被误配了 {@code loginlog:view} 也不能看到别人的登录轨迹。
 */
@Slf4j
@Tag(name = "登录日志", description = "登录日志查询（管理端）")
@RestController
@RequestMapping("/login-log")
public class LoginLogController {

    @Resource
    private LoginLogService loginLogService;

    /**
     * 分页查询登录日志
     */
    @Operation(summary = "分页查询登录日志")
    @GetMapping("/list")
    @Permission(value = "loginlog:view", userType = UserType.STAFF)
    public Result<Page<LoginLogVO>> list(ProxyRequest q, LoginLogQueryRequest request) {
        assertPlatformStaff(q.getUserInfo());
        Page<?> page = q.getPage();
        Page<LoginLog> logPage = loginLogService.findPage(page, request);
        return Result.success(logPage.transform(LoginLogConverter.INSTANCE::toLoginLogVO));
    }

    private void assertPlatformStaff(UserInfo userInfo) {
        if (!userInfo.isPlatformStaff()) {
            throw new PermissionException(I18N.msg(AuthI18nKey.AUTH_LOGIN_LOG_PLATFORM_ONLY));
        }
    }

}
