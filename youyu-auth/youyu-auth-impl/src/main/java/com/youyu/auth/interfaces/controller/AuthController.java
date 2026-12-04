package com.youyu.auth.interfaces.controller;

import com.youyu.auth.constant.AuthI18nKey;
import com.youyu.common.constant.ApiHeaderConstants;
import com.youyu.auth.api.JwtTokenProvider;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.DeviceManagementService;
import com.youyu.auth.application.service.LoginApplicationService;
import com.youyu.auth.application.service.OnlineUserService;
import com.youyu.auth.interfaces.converter.LoginConverter;
import com.youyu.auth.interfaces.vo.DeviceInfoVO;
import com.youyu.auth.interfaces.vo.LoginVO;
import com.youyu.auth.interfaces.vo.PresenceVO;
import com.youyu.auth.interfaces.vo.RefreshTokenVO;
import com.youyu.auth.application.dto.LoginRequest;
import com.youyu.auth.application.dto.LoginResponse;
import com.youyu.auth.application.dto.RefreshTokenRequest;
import com.youyu.auth.application.dto.RefreshTokenResponse;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.security.encrypt.EncryptResponse;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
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
    private OnlineUserService onlineUserService;
    @Resource
    private JwtTokenProvider jwtTokenProvider;

    /** Refresh Token 的 Cookie 名 */
    private static final String REFRESH_TOKEN_COOKIE = "refresh_token";

    /** Cookie 是否带 Secure：本地 http 调试需关闭，HTTPS 环境必须为 true */
    @Value("${security.refresh-cookie.secure:true}")
    private boolean refreshCookieSecure;

    /** Cookie Path，必须是浏览器可见的外部路径（网关 /api 前缀 + 服务内路径） */
    @Value("${security.refresh-cookie.path:/api/auth/sso}")
    private String refreshCookiePath;

    @PostMapping("/login")
    @EncryptResponse
    @Permission(Permission.NONE)
    public Result<LoginVO> login(ProxyRequest q, @Valid @RequestBody LoginRequest request,
                                 @RequestHeader(value = ApiHeaderConstants.CLIENT_SCENE, required = false) String clientScene,
                                 HttpServletResponse response) {
        LoginResponse loginResponse = loginApplicationService.login(request, q.getClientIp(), q.getUserAgent());
        LoginVO vo = LoginConverter.INSTANCE.toLoginVO(loginResponse);
        if (isWebScene(clientScene)) {
            // Web 场景：refresh token 只进 HttpOnly Cookie，响应体里不返回
            vo.setRefreshToken(null);
            writeRefreshCookie(response, loginResponse.getRefreshToken(), loginResponse.isRemember());
        }
        return Result.success(vo);
    }

    @PostMapping("/refresh")
    @Permission(Permission.NONE)
    public Result<RefreshTokenVO> refreshToken(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(value = REFRESH_TOKEN_COOKIE, required = false) String cookieToken,
            @RequestHeader(value = ApiHeaderConstants.CLIENT_SCENE, required = false) String clientScene,
            HttpServletResponse response) {
        // App 走请求体，Web 走 HttpOnly Cookie；两者都存在时优先请求体
        String refreshToken = request != null && request.getRefreshToken() != null
                && !request.getRefreshToken().isBlank()
                ? request.getRefreshToken() : cookieToken;
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_REFRESH_TOKEN_REQUIRED));
        }
        RefreshTokenResponse tokenResponse = loginApplicationService.refreshToken(refreshToken);
        RefreshTokenVO vo = LoginConverter.INSTANCE.toRefreshTokenVO(tokenResponse);
        if (isWebScene(clientScene)) {
            vo.setRefreshToken(null);
            writeRefreshCookie(response, tokenResponse.getRefreshToken(), tokenResponse.isRemember());
        }
        return Result.success(vo);
    }

    @PostMapping("/logout")
    @Permission(Permission.LOGIN)
    public Result<Void> logout(ProxyRequest q, HttpServletResponse response) {
        UserInfo userInfo = q.getUserInfo();
        loginApplicationService.logout(userInfo.getSid(), userInfo.getUserType(), userInfo.getDeviceId());
        clearRefreshCookie(response);
        return Result.success();
    }

    @PostMapping("/logout-all")
    @Permission(Permission.LOGIN)
    public Result<Void> logoutAll(ProxyRequest q, HttpServletResponse response) {
        UserInfo userInfo = q.getUserInfo();
        loginApplicationService.logoutAll(userInfo.getSid(), userInfo.getUserType(), q.getDeviceId());
        clearRefreshCookie(response);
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
        boolean online = onlineUserService.isUserOnline(userId, userType);
        return Result.success(online);
    }

    @GetMapping("getLastActiveTime")
    @Permission(Permission.STAFF)
    public Result<Long> getLastActiveTime(@RequestParam(name = "userId") Long userId,
                                            @RequestParam(name = "userType") Integer userType) {
        return Result.success(onlineUserService.getLastActiveTime(userId, userType));
    }

    @GetMapping("getPresenceInfo")
    @Permission(Permission.STAFF)
    public Result<PresenceVO> getPresenceInfo(@RequestParam(name = "userId") Long userId,
                                              @RequestParam(name = "userType") Integer userType) {
        return Result.success(onlineUserService.getPresenceInfo(userId, userType));
    }

    /**
     * 网关验签后注入的内部头决定客户端场景；缺失时按 API 处理，保证非浏览器客户端可用。
     */
    private boolean isWebScene(String clientScene) {
        return "WEB".equalsIgnoreCase(clientScene);
    }

    /**
     * 下发 refresh token Cookie。
     * <p>
     * remember=true 带 Max-Age（持久 Cookie），false 不带（会话 Cookie，关闭浏览器即失效）。
     */
    private void writeRefreshCookie(HttpServletResponse response, String token, boolean remember) {
        if (token == null || token.isBlank()) {
            return;
        }
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(REFRESH_TOKEN_COOKIE, token)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Lax")
                .path(refreshCookiePath);
        if (remember) {
            builder.maxAge(Duration.ofSeconds(jwtTokenProvider.getRefreshTokenTtl()));
        }
        response.addHeader(HttpHeaders.SET_COOKIE, builder.build().toString());
    }

    /**
     * 清除 refresh token Cookie（登出时调用）。
     */
    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite("Lax")
                .path(refreshCookiePath)
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
