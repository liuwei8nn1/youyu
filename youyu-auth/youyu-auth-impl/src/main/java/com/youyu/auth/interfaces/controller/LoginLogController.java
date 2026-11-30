package com.youyu.auth.interfaces.controller;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.LoginLogService;
import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.infrastructure.persistence.entity.LoginLogDO;
import com.youyu.auth.interfaces.vo.LoginLogVO;
import com.youyu.common.context.UserType;
import com.youyu.common.context.UserInfo;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
@RestController
@RequestMapping("/login-log")
public class LoginLogController {

    @Resource
    private LoginLogService loginLogService;

    /**
     * 分页查询登录日志
     *
     * @param username  登录名（模糊）
     * @param ip        来源 IP（模糊）
     * @param success   是否成功：true-只看成功，false-只看失败，空-全部
     * @param startTime 起始时间（含）
     * @param endTime   结束时间（含）
     */
    @GetMapping("/list")
    @Permission(value = "loginlog:view", userType = UserType.STAFF)
    public Result<Page<LoginLogVO>> list(ProxyRequest q,
                                         @RequestParam(value = "username", required = false) String username,
                                         @RequestParam(value = "ip", required = false) String ip,
                                         @RequestParam(value = "success", required = false) Boolean success,
                                         @RequestParam(value = "startTime", required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                         @RequestParam(value = "endTime", required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endTime) {
        assertPlatformStaff(q.getUserInfo());
        Page<LoginLogDO> page = q.getPage();
        Page<LoginLog> logPage = loginLogService.findPage(page, username, ip, success, startTime, endTime);
        Page<LoginLogVO> result = new Page<>(logPage.getCurrent(), logPage.getSize(), logPage.getTotal());
        result.setRecords(logPage.getRecords().stream().map(LoginLogController::toVO).toList());
        return Result.success(result);
    }

    private void assertPlatformStaff(UserInfo userInfo) {
        if (!userInfo.isPlatformStaff()) {
            throw new PermissionException("仅平台员工可查看登录日志");
        }
    }

    private static LoginLogVO toVO(LoginLog log) {
        return LoginLogVO.builder()
                .id(log.getId() != null ? String.valueOf(log.getId()) : null)
                .identityId(log.getIdentityId() != null ? String.valueOf(log.getIdentityId()) : null)
                .userId(log.getUserId() != null ? String.valueOf(log.getUserId()) : null)
                .username(log.getUsername())
                .userType(log.getUserType())
                .loginType(log.getLoginType())
                .clientType(log.getClientType())
                .success(log.getSuccess())
                .failReason(log.getFailReason())
                .ip(log.getIp())
                .userAgent(log.getUserAgent())
                .loginTime(log.getLoginTime())
                .build();
    }
}
