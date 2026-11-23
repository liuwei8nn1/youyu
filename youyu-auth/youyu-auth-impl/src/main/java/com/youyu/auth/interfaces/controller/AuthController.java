package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.DeviceManagementService;
import com.youyu.auth.application.service.LoginApplicationService;
import com.youyu.auth.infrastructure.persistence.redis.AuthRedisService;
import com.youyu.auth.interfaces.converter.LoginConverter;
import com.youyu.auth.interfaces.vo.DeviceInfoVO;
import com.youyu.auth.interfaces.vo.LoginVO;
import com.youyu.auth.interfaces.vo.RefreshTokenVO;
import com.youyu.auth.application.dto.LoginRequest;
import com.youyu.auth.application.dto.LoginResponse;
import com.youyu.auth.application.dto.RefreshTokenResponse;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserInfo;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.security.encrypt.EncryptResponse;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/sso")
public class AuthController {

    @Resource
    private LoginApplicationService loginApplicationService;
    @Resource
    private DeviceManagementService deviceManagementService;
    @Resource
    private AuthRedisService authRedisService;

    @PostMapping("/login")
    @EncryptResponse
    @Permission(Permission.NONE)
    public Result<LoginVO> login(ProxyRequest q, @Valid @RequestBody LoginRequest request) {
        LoginResponse response = loginApplicationService.login(request, q.getClientIp(), q.getUserAgent());
        LoginVO vo = LoginConverter.INSTANCE.toLoginVO(response);
        return Result.success(vo);
    }

    @PostMapping("/refresh")
    @Permission(Permission.NONE)
    public Result<RefreshTokenVO> refreshToken(@RequestParam("refreshToken") String refreshToken) {
        RefreshTokenResponse response = loginApplicationService.refreshToken(refreshToken);
        RefreshTokenVO vo = LoginConverter.INSTANCE.toRefreshTokenVO(response);
        return Result.success(vo);
    }

    @PostMapping("/logout")
    @Permission(Permission.LOGIN)
    public Result<Void> logout(ProxyRequest q) {
        UserInfo userInfo = q.getUserInfo();
        loginApplicationService.logout(userInfo.getSid(), userInfo.getUserType(), userInfo.getDeviceId());
        return Result.success();
    }

    @PostMapping("/logout-all")
    @Permission(Permission.LOGIN)
    public Result<Void> logoutAll(ProxyRequest q) {
        UserInfo userInfo = q.getUserInfo();
        loginApplicationService.logoutAll(userInfo.getSid(), userInfo.getUserType(), q.getDeviceId());
        return Result.success();
    }

    @GetMapping("/sessions")
    @Permission(Permission.LOGIN)
    public Result<List<DeviceInfoVO>> getSessions(ProxyRequest q) {
        UserInfo userInfo = q.getUserInfo();
        List<DeviceInfoVO> devices = deviceManagementService.getOnlineDevices(userInfo.getSid(), userInfo.getUserType());
        return Result.success(devices);
    }

    @PostMapping("kickSession")
    @Permission(Permission.LOGIN)
    public Result<Void> kickSession(ProxyRequest q, @RequestParam Long targetDeviceId) {
        UserInfo userInfo = q.getUserInfo();
        deviceManagementService.kickDevice(userInfo.getSid(), userInfo.getUserType(), targetDeviceId);
        return Result.success();
    }

    @GetMapping("checkPresence")
    @Permission(Permission.STAFF)
    public Result<Boolean> checkPresence(@RequestParam(name = "userId") Long userId,
                                          @RequestParam(name = "userType") Integer userType) {
        boolean online = authRedisService.isUserOnline(userId, userType);
        return Result.success(online);
    }

    @GetMapping("getLastActiveTime")
    @Permission(Permission.STAFF)
    public Result<Long> getLastActiveTime(@RequestParam(name = "userId") Long userId,
                                            @RequestParam(name = "userType") Integer userType) {
        Long lastActiveTime = authRedisService.getLastActiveTime(userId, userType);
        return Result.success(lastActiveTime);
    }

    @GetMapping("getPresenceInfo")
    @Permission(Permission.STAFF)
    public Result<AuthRedisService.PresenceInfo> getPresenceInfo(@RequestParam(name = "userId") Long userId,
                                                                  @RequestParam(name = "userType") Integer userType) {
        AuthRedisService.PresenceInfo info = authRedisService.getLastActiveInfo(userId, userType);
        return Result.success(info);
    }
}
