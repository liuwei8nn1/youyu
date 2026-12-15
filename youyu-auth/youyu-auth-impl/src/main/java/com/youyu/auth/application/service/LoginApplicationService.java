package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;

import com.youyu.auth.api.model.AuthRedisKey;
import com.youyu.auth.application.dto.*;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.command.LoginLogRecordCmd;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserDeviceRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.domain.service.LoginPolicyDomainService;
import com.youyu.auth.domain.service.LoginPolicyDomainService.LoginMode;
import com.youyu.auth.infrastructure.external.adapter.UserServiceAdapter;
import com.youyu.auth.infrastructure.persistence.config.LoginModeConfig;
import com.youyu.auth.infrastructure.persistence.redis.AuthRedisService;
import com.youyu.auth.api.JwtTokenProvider;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.common.context.UserInfo;
import com.youyu.user.api.dto.UserLoginInfo;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;

/**
 * 登录应用服务
 */
@Slf4j
@Service
public class LoginApplicationService {

    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private UserDeviceRepository userDeviceRepository;
    @Resource
    private UserRoleRepository userRoleRepository;
    @Resource
    private RoleRepository roleRepository;
    @Resource
    private JwtTokenProvider jwtTokenProvider;
    @Resource
    private AuthRedisService authRedisService;
    @Resource
    private LoginModeConfig loginModeConfig;
    @Resource
    private UserServiceAdapter userServiceAdapter;
    @Resource
    private LoginLogService loginLogService;
    @Resource
    private SmsCodeApplicationService smsCodeApplicationService;

    private final LoginPolicyDomainService loginPolicyDomainService = new LoginPolicyDomainService();

    /** 登录失败次数阈值，达到后临时锁定账号 */
    @org.springframework.beans.factory.annotation.Value("${auth.login-fail.max-attempts:5}")
    private int maxLoginFailAttempts;

    /** 登录失败计数窗口（秒），窗口内连续失败才累加 */
    @org.springframework.beans.factory.annotation.Value("${auth.login-fail.window-seconds:300}")
    private long loginFailWindowSeconds;

    /** 账号临时锁定时长（秒） */
    @org.springframework.beans.factory.annotation.Value("${auth.login-fail.lock-seconds:900}")
    private long loginFailLockSeconds;

    /**
     * IP 维度失败阈值放大倍数。
     * <p>
     * IP 维度只统计「用户不存在」这类拿不到账号标识的失败，同一出口 IP（公司/NAT）下
     * 多用户共享，故阈值比账号维度更宽松以降低误伤；任何一次成功登录都会清零，误伤概率已很低。
     */
    @org.springframework.beans.factory.annotation.Value("${auth.login-fail.ip-attempts-multiplier:2}")
    private int ipAttemptsMultiplier;

    /**
     * refresh 时设备记录校验间隔 = AccessToken TTL × 该倍数。
     * <p>
     * 默认 5：15 分钟 × 5 = 75 分钟最多回查一次 yy_user_device，
     * 避免每次 refresh 都打 DB，同时让长期会话也能发现设备行被清掉。
     */
    @org.springframework.beans.factory.annotation.Value("${auth.device-check.interval-multiplier:5}")
    private long deviceCheckIntervalMultiplier;

    /**
     * 用户登录
     *
     * @param request 登录请求
     * @param ip      客户端IP
     * @param userAgent User-Agent
     * @return 登录响应（包含Token）
     */
    @Transactional
    public LoginResponse login(LoginRequest request, String ip, String userAgent) {
        log.info("用户登录，loginType: {}, credential: {}, deviceUniqueId: {}",
                request.getLoginType(), maskCredential(request.getCredential()), request.getDeviceUniqueId());

        // 获取用户类型（从请求中获取，如果未提供则默认为普通用户）
        Integer userType = request.getUserType() != null ? request.getUserType() : 1; // 默认 user
        // 日志里手机号 / 邮箱按脱敏值记录，只有用户名登录才落原文（它本身就是账号名）
        String auditName = auditUsername(request);
        LoginLogRecordCmd logBase = LoginLogRecordCmd.builder()
                .username(auditName)
                .userType(userType)
                .loginType(request.getLoginType())
                .clientType(request.getClientType())
                .ip(ip)
                .userAgent(userAgent)
                .deviceUniqueId(request.getDeviceUniqueId())
                .build();

        // 手机号登录先校验短信验证码，再查用户：
        // 放在查用户之前，未发码 / 码错 / 码过期都不会暴露「这个号是否注册过」，
        // 与下面「用户不存在也返回密码错误文案」的防枚举口径保持一致。
        // 邮箱验证码尚未接入，只做了手机号。
        if ("PHONE".equals(request.getLoginType())) {
            smsCodeApplicationService.verifyCode(request.getCredential(), request.getVerifyCode());
        }

        // 根据登录类型查询用户信息（调用 user ）；null 表示账号不存在
        UserLoginInfo userInfo = queryUserByLoginType(request, ip);
        if (userInfo == null) {
            // 用户不存在：与"密码错误"返回完全一致的文案，消除用户名枚举信号；
            // 日志里也只记登录名与来源，便于排查撞库
            recordFailure(logBase.toBuilder().failReason(LoginLogService.REASON_USER_NOT_FOUND).build());
            throw BusinessFaultException.of(AuthI18nKey.AUTH_LOGIN_BAD_CREDENTIALS);
        }
        String username = userInfo.getUsername();

        // 查询用户身份：user 服务按用户名/手机号/邮箱查到的就是身份ID，直接按主键取
        UserIdentity userIdentity = userIdentityRepository.findById(userInfo.getIdentityId())
                .filter(identity -> Objects.equals(identity.getUserType(), userType))
                .orElse(null);
        if (userIdentity == null) {
            // 身份与 userType 不匹配（比如拿顾客账号走员工入口）
            recordFailure(logBase.toBuilder()
                    .identityId(userInfo.getIdentityId())
                    .failReason(LoginLogService.REASON_USER_NOT_FOUND)
                    .build());
            throw BusinessFaultException.of(GenericErrorCode.RESOURCE_NOT_FOUND);
        }

        // 获取用户身份ID (sid) 与业务用户ID（员工=employeeId，顾客=身份ID自身）
        Long userIdentityId = userIdentity.getId();
        Long userId = userIdentity.getUserId();

        // 验证用户状态
        if (!userIdentity.isActive()) {
            recordFailure(logBase.toBuilder()
                    .identityId(userIdentityId).userId(userId)
                    .failReason(LoginLogService.REASON_DISABLED)
                    .build());
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_IDENTITY_DISABLED);
        }

        // 防暴力破解：密码校验前先检查账号是否临时锁定
        if (authRedisService.isAccountLocked(userIdentityId, userType)) {
            recordFailure(logBase.toBuilder()
                    .identityId(userIdentityId).userId(userId)
                    .failReason(LoginLogService.REASON_LOCKED)
                    .build());
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_LOGIN_LOCKED);
        }

        // 验证密码（仅用户名登录需要）
        if ("USERNAME".equals(request.getLoginType())) {
            if (!userIdentity.verifyPassword(request.getPassword(), userIdentity.getPassword())) {
                // 密码错误：失败计数 +1，达到阈值锁定账号
                recordLoginFailure(userIdentityId, userType);
                recordFailure(logBase.toBuilder()
                        .identityId(userIdentityId).userId(userId)
                        .failReason(LoginLogService.REASON_BAD_CREDENTIALS)
                        .build());
                throw BusinessFaultException.of(AuthI18nKey.AUTH_LOGIN_BAD_CREDENTIALS);
            }
        }
        // 检查用户是否被禁用（Redis），禁用标记按身份维度存
        if (authRedisService.isUserDisabled(userIdentityId, userType)) {
            recordFailure(logBase.toBuilder()
                    .identityId(userIdentityId).userId(userId)
                    .failReason(LoginLogService.REASON_DISABLED)
                    .build());
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_LOGIN_DISABLED_REASON,  authRedisService.getDisableReason(userIdentityId, userType));
        }

        // 加载用户角色（编码 + ID 都写入 Token：编码供业务判断，ID 供精确指向某条角色）
        List<Role> loginRoles = loadRoles(userIdentityId);
        List<String> roleList = CollectionUtil.toList(loginRoles, Role::getRoleCode);
        List<Long> roleIdList = CollectionUtil.toList(loginRoles, Role::getId);

        // 根据登录模式确定需要踢出的设备（委托领域服务做纯业务决策）
        LoginModeConfig.LoginMode configMode = loginModeConfig.parseGlobalMode();
        LoginMode domainMode = convertLoginMode(configMode);
        int maxDevices = configMode.getMaxDevices();

        List<UserDevice> onlineDevices = userDeviceRepository.findOnlineByIdentityId(userIdentityId);
        List<Long> devicesToKick = loginPolicyDomainService.determineDevicesToKick(
                onlineDevices, request.getDeviceUniqueId(), domainMode, maxDevices);

        // 从在线设备列表中查找当前设备
        UserDevice currDevice = CollectionUtil.findFirst(onlineDevices,
                d -> d.getDeviceUniqueId().equals(request.getDeviceUniqueId()));

        // 当前设备不在在线列表中，需要从数据库查询（可能是离线状态）
        if (currDevice == null) {
            currDevice = userDeviceRepository.findByIdentityIdAndDeviceUniqueId(userIdentityId, request.getDeviceUniqueId()).orElse(null);
        }
        
        if (currDevice == null) {
            // 新设备，创建记录
            currDevice = UserDevice.create(userIdentityId, request.getDeviceUniqueId(),
                    request.getClientType(), ip, userAgent);
            userDeviceRepository.save(currDevice);
        } else {
            // 已有设备，更新信息
            currDevice.updateLoginInfo(request.getClientType(), ip, userAgent);
            userDeviceRepository.updateLoginInfo(currDevice);
        }

        // 获取设备ID
        Long deviceId = currDevice.getId();

        // 批量执行 Redis 操作（使用管道提升性能）
        executeLoginRedisOperations(userIdentityId, userType, deviceId, devicesToKick);
        
        if (!devicesToKick.isEmpty()) {
            log.info("踢出设备，userId: {}, devices: {}", userId, devicesToKick);
        }

        // 生成 Access Token + Refresh Token
        // Token 中携带 merchantId / isOwner，网关据此注入 YY-Merchant-Id，
        // 下游服务据此强制商户数据边界（平台员工 merchantId 为 0，不受约束）
        UserInfo tokenUserInfo = UserInfo.builder()
                .sid(userIdentityId)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(StringUtil.join(roleList, t -> t))
                .roleIds(StringUtil.join(roleIdList, t -> String.valueOf(t)))
                .deviceId(deviceId)
                .merchantId(userInfo.getMerchantId())
                .isOwner(Boolean.TRUE.equals(userInfo.getOwner()))
                // 初始密码未改：标记进 Token，网关据此只放行改密相关接口
                .mustChangePassword(userIdentity.isMustChangePassword())
                // 登录即视为已完成一次设备校验
                .lastVerifiedAt(nowEpochSeconds())
                .build();
        boolean rememberMe = Boolean.TRUE.equals(request.getRememberMe());
        String accessToken = jwtTokenProvider.generateAccessToken(tokenUserInfo);
        String refreshToken = jwtTokenProvider.generateRefreshToken(tokenUserInfo, rememberMe);

        // 登录成功：清空失败计数（账号维度 + IP 维度）
        authRedisService.resetLoginFail(userIdentityId, userType);
        authRedisService.resetLoginFailByIp(ip);

        log.info("用户登录成功，userId: {}, userType: {}, merchantId: {}, isOwner: {}, deviceUniqueId: {}, deviceId: {}",
                userId, userType, userInfo.getMerchantId(), userInfo.getOwner(),
                request.getDeviceUniqueId(), deviceId);

        loginLogService.recordSuccess(logBase.toBuilder()
                .identityId(userIdentityId).userId(userId).username(username)
                .build());

        // 返回登录响应
        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .remember(rememberMe)
                .userId(userId)
                .username(username)
                .userType(userType)
                .merchantId(userInfo.getMerchantId() == null
                        ? null : String.valueOf(userInfo.getMerchantId()))
                .roles(roleList)
                .mustChangePassword(userIdentity.isMustChangePassword())
                .build();
    }

    /**
     * 加载用户角色实体列表
     *
     * @param userIdentityId 用户身份ID
     * @return 角色列表，无角色时返回空列表
     */
    private List<Role> loadRoles(Long userIdentityId) {
        List<UserRole> userRoles = userRoleRepository.findByUserIdentityId(userIdentityId);
        if (CollectionUtil.isEmpty(userRoles)) {
            return Collections.emptyList();
        }
        List<Long> roleIds = CollectionUtil.toList(userRoles, UserRole::getRoleId);
        return roleRepository.findByIds(roleIds);
    }

    /**
     * 根据登录类型查询用户信息
     * <p>
     * 查不到返回 {@code null}（由调用方统一按「用户名或密码错误」响应并落日志），
     * 用户不存在时按 IP 记录失败计数（此时拿不到账号标识，只能依赖 IP 防高频探测）。
     */
    private @Nullable UserLoginInfo queryUserByLoginType(LoginRequest request, String ip) {
        String loginType = request.getLoginType();
        String credential = request.getCredential();
        Integer userType = request.getUserType() != null ? request.getUserType() : 1; // 默认 user

        UserLoginInfo userInfo = switch (loginType) {
            case "USERNAME" -> userServiceAdapter.findByUsername(credential, userType).orElse(null);
            case "PHONE" -> userServiceAdapter.findByPhone(credential, userType).orElse(null);
            // EMAIL 未开放：没有邮箱验证码通道，只能靠密码，而邮箱登录当前不走密码校验，
            // 放进来等于免密登录。白名单已在 LoginRequest#validate 里挡掉，这里不再列分支。
            default -> throw ClientFaultException.of(BaseI18nKey.COMMON_INVALID_PARAM);
        };

        if (userInfo == null) {
            // 用户不存在：与"密码错误"返回完全一致的文案，消除用户名枚举信号。
            // IP 维度只做冷却计数（达到阈值后暂停累加），不在入口硬拦截，
            // 避免误伤同一出口 IP（NAT/公司）下的合法账号登录。
            if (!authRedisService.isIpLocked(ip)) {
                recordLoginFailureByIp(ip);
            }
        }
        return userInfo;
    }

    /**
     * 登录日志里记录的「登录名」：用户名直接落原文，手机号/邮箱脱敏，
     * 避免日志表变成一份明文通讯录。
     */
    private String auditUsername(LoginRequest request) {
        return "USERNAME".equals(request.getLoginType())
                ? request.getCredential()
                : maskCredential(request.getCredential());
    }

    /**
     * 落一条失败日志（独立事务，不随登录事务回滚）
     */
    private void recordFailure(LoginLogRecordCmd cmd) {
        loginLogService.recordFailure(cmd);
    }

    /**
     * 脱敏凭证信息（日志用）
     */
    private String maskCredential(String credential) {
        if (credential == null || credential.length() <= 2) {
            return "***";
        }
        return credential.charAt(0) + "***" + credential.charAt(credential.length() - 1);
    }

    /**
     * 记录一次登录失败：计数 +1，达到阈值则临时锁定账号
     */
    private void recordLoginFailure(Long identityId, Integer userType) {
        long attempts = authRedisService.incrLoginFail(identityId, userType, loginFailWindowSeconds);
        if (attempts >= maxLoginFailAttempts) {
            authRedisService.lockAccount(identityId, userType, loginFailLockSeconds);
            log.warn("账号登录失败次数过多，已临时锁定: identityId={}, userType={}, attempts={}",
                    identityId, userType, attempts);
        }
    }

    /**
     * 记录一次「用户不存在」失败（按 IP 维度）：计数 +1，达到阈值则进入 IP 冷却。
     * <p>
     * 阈值使用账号阈值的 {@code ipAttemptsMultiplier} 倍（默认 2），
     * 因为同一出口 IP 下可能有多用户共享，放大以降低误伤；密码错误不计入 IP 维度（只计账号）。
     * <p>
     * 达到阈值后的 IP 锁仅作为冷却计数开关（{@link #queryUserByLoginType} 中未锁才继续累加），
     * 不做登录入口硬拦截，以免误伤共享出口下的合法账号登录。
     */
    private void recordLoginFailureByIp(String ip) {
        long ipThreshold = (long) maxLoginFailAttempts * ipAttemptsMultiplier;
        long attempts = authRedisService.incrLoginFailByIp(ip, loginFailWindowSeconds);
        if (attempts >= ipThreshold) {
            authRedisService.lockIp(ip, loginFailLockSeconds);
            log.warn("IP 登录失败（用户不存在）次数过多，已临时锁定: ip={}, attempts={}, threshold={}",
                    ip, attempts, ipThreshold);
        }
    }

    /**
     * 刷新 Token
     * <p>
     * 注意：deviceId 从 Refresh Token 中解析，不需要前端传递
     * 这样可以避免 deviceId 泄漏问题，也符合 OAuth 2.0 标准
     * <p>
     * Refresh Token 滚动刷新策略：
     * - 每次刷新生成新的 Refresh Token
     * - 旧 Token 依靠 JWT 有效期自然过期（无需额外存储）
     * - 如果被踢出，通过 Redis "exit" 标记立即失效
     *
     * @param refreshToken Refresh Token
     * @return 新的 Token
     */
    public RefreshTokenResponse refreshToken(String refreshToken) {
        // 1. 验证 Refresh Token 签名、有效期
        Claims claims;
        try {
            claims = jwtTokenProvider.validateToken(refreshToken);
        } catch (ExpiredJwtException e) {
            // 长期会话自然结束（老用户隔很久回来）：不是接口故障，返回 200 + 专用业务码，
            // 前端据此清理本地会话并跳登录页，不能落进 5xx。
            // 这里必须显式 throw：后面的 claims 依赖编译器「一定不会往下走」的判断，
            // 换成 AssertBusiness.failWithCode 会报「变量可能未初始化」。
            throw BusinessFaultException.withKey(GenericErrorCode.REFRESH_TOKEN_EXPIRED, BaseI18nKey.AUTH_REFRESH_TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            // 签名错误、格式非法等真正的认证失败，保持 401。
            // 注意 JwtTokenProvider#validateToken 会把非过期类 JwtException 统一包成
            // IllegalArgumentException，所以两种类型都要接，只接 JwtException 会漏掉签名错误。
            throw AuthFailException.of(BaseI18nKey.AUTH_TOKEN_INVALID);
        }
        // access token 不能拿来刷新，避免长短期凭据混用
        if (!jwtTokenProvider.isRefreshToken(claims)) {
            throw AuthFailException.of(BaseI18nKey.AUTH_TOKEN_INVALID);
        }
        UserInfo userInfo = jwtTokenProvider.getUserInfo(claims);
        Long userIdentityId = userInfo.getSid();  // 从 Token 中解析 sid
        Long deviceId = userInfo.getDeviceId(); // 从 Token 中解析 deviceId
        Long userId = userInfo.getUserId();
        Integer userType = userInfo.getUserType();
        String username = userInfo.getUsername();
        // 沿用原会话的"记住登录"标记，避免滚动刷新把长会话刷成短会话
        boolean remember = jwtTokenProvider.isRemember(claims);

        log.info("刷新Token，userId: {}, deviceId: {}", userId, deviceId);

        // 2. 检查用户是否被禁用
        if (authRedisService.isUserDisabled(userIdentityId, userType)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_IDENTITY_DISABLED);
        }

        // 3. 检查设备是否在线（使用 deviceId，Long类型）
        if (!authRedisService.isDeviceOnline(userIdentityId, userType, deviceId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BaseI18nKey.AUTH_DEVICE_OFFLINE);
        }

        // 3.1 按间隔回查设备记录：默认 5 × AccessToken TTL = 75 分钟最多查一次。
        // 负向 Redis 标记无法区分「正常在线」和「Redis/DB 被清过」，这里兜住长期会话；
        // 旧 Token 没有 lastVerifiedAt 时先校验一次，校验通过后随新 Token 继续携带。
        long now = nowEpochSeconds();
        Long lastVerifiedAt = userInfo.getLastVerifiedAt();
        long checkIntervalSeconds = jwtTokenProvider.getAccessTokenTtl()
                * Math.max(1L, deviceCheckIntervalMultiplier);
        if (lastVerifiedAt == null || now - lastVerifiedAt >= checkIntervalSeconds) {
            if (!userDeviceRepository.isOnlineDevice(userIdentityId, deviceId)) {
                throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_LOGIN_DEVICE_INVALID);
            }
            lastVerifiedAt = now;
            log.info("刷新Token时完成设备校验，userId: {}, deviceId: {}", userId, deviceId);
        }

        // 4. 角色直接从 Token 中带出，不额外查库（角色变更在 Token 过期后生效）
        List<String> roleList = userInfo.getRoleList();
        List<String> roleIdList = userInfo.getRoleIdList().stream().map(String::valueOf).toList();

        // 5. 生成新的 Access Token
        // 沿用 Token 中的 merchantId / isOwner；若用户归属已变更，最迟在 Token 过期后生效
        UserInfo tokenUserInfo = UserInfo.builder()
                .sid(userIdentityId)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(StringUtil.join(roleList, t -> t))
                .roleIds(StringUtil.join(roleIdList, t -> t))
                .deviceId(deviceId)
                .merchantId(userInfo.getMerchantId())
                .isOwner(userInfo.getIsOwner())
                // 滚动刷新不改「必须先改密」状态：只有本人真正改密才会清掉
                .mustChangePassword(userInfo.mustChangePassword())
                // 本次校验过则更新，未到间隔则原样延续
                .lastVerifiedAt(lastVerifiedAt)
                .build();
        String newAccessToken = jwtTokenProvider.generateAccessToken(tokenUserInfo);

        // 6. 生成新的 Refresh Token（滚动刷新），沿用原会话的记住登录标记
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(tokenUserInfo, remember);

        // 7. 更新在线状态（利用 Token 刷新机制，每15分钟更新一次）
        authRedisService.updatePresence(userIdentityId, userType, deviceId);

        log.info("Token刷新成功，userId: {}, deviceId: {}", userId, deviceId);

        return RefreshTokenResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
                .remember(remember)
                .build();
    }

    /**
     * 用户登出（当前设备）
     *
     * @param identityId 用户身份ID
     * @param deviceId 设备ID（UserDevice表的id，Long类型）
     */
    @Transactional
    public void logout(Long identityId, Integer userType, Long deviceId) {
        log.info("用户登出，identityId: {}, deviceId: {}", identityId, deviceId);

        // 使用管道批量执行 Redis 操作
        String deviceKey = AuthRedisKey.calcDeviceKey(identityId, userType, String.valueOf(deviceId));
        String presenceKey = AuthRedisKey.calcPresenceKey(identityId, userType);
        long ttl = jwtTokenProvider.getRefreshTokenTtl();
        
        RedisUtil.execInPipeline(redisOps -> {
            // 1. 标记设备离线
            redisOps.opsForValue().set(deviceKey, "exit", ttl, TimeUnit.SECONDS);
            
            // 2. 删除用户在线状态
            redisOps.delete(presenceKey);
        });

        // 3. 更新数据库设备状态 - 使用 deviceId（Long类型）
        userDeviceRepository.markOffline(identityId, userType, deviceId);

        log.info("用户登出成功，identityId: {}, deviceId: {}", identityId, deviceId);
    }

    /**
     * 退出所有设备
     *
     * @param identityId 用户身份ID
     */
    public void logoutAll(Long identityId, Integer userType, @Nullable Long excludeDeviceId) {
        log.info("退出所有设备，identityId: {}", identityId);

        // 1. 查询所有在线设备
        List<UserDevice> onlineDevices = userDeviceRepository.findOnlineByIdentityId(identityId, excludeDeviceId);

        if (!onlineDevices.isEmpty()) {
            // 2. 使用管道批量标记所有设备离线
            List<Long> deviceIds = CollectionUtil.toList(onlineDevices, UserDevice::getId);
            long ttl = jwtTokenProvider.getRefreshTokenTtl();
            String presenceKey = AuthRedisKey.calcPresenceKey(identityId, userType);

            RedisUtil.execInPipeline(redisOps -> {
                for (Long deviceId : deviceIds) {
                    String deviceKey = AuthRedisKey.calcDeviceKey(identityId, userType, String.valueOf(deviceId));
                    redisOps.opsForValue().set(deviceKey, "exit", ttl, TimeUnit.SECONDS);
                }

                // 删除用户在线状态
                redisOps.delete(presenceKey);
            });
        }

        // 3. 更新数据库所有设备状态为离线 - 使用 deviceId（Long类型）
        for (UserDevice device : onlineDevices) {
            userDeviceRepository.markOffline(identityId, userType, device.getId());
        }

        log.info("退出所有设备成功，identityId: {}, count: {}", identityId, onlineDevices.size());
    }

    /**
     * 执行登录相关的 Redis 操作（使用管道批量执行以提升性能）
     *
     * @param identityId 用户身份ID
     * @param userType     用户类型
     * @param deviceId     设备ID
     * @param devicesToKick 需要踢出的设备ID列表
     */
    private void executeLoginRedisOperations(Long identityId, Integer userType, Long deviceId, List<Long> devicesToKick) {
        RedisUtil.execInPipeline(redisOps -> {
            // 1. 标记被踢设备离线
            if (!devicesToKick.isEmpty()) {
                long ttl = jwtTokenProvider.getRefreshTokenTtl();
                for (Long kickDeviceId : devicesToKick) {
                    String key = AuthRedisKey.calcDeviceKey(identityId, userType, String.valueOf(kickDeviceId));
                    redisOps.opsForValue().set(key, "exit", ttl, TimeUnit.SECONDS);
                }
            }
            
            // 2. 标记当前设备在线（删除可能存在的"exit"标记）
            String currentDeviceKey = AuthRedisKey.calcDeviceKey(identityId, userType, String.valueOf(deviceId));
            redisOps.delete(currentDeviceKey);
            
            // 3. 更新用户在线状态
            String presenceKey = AuthRedisKey.calcPresenceKey(identityId, userType);
            long now = System.currentTimeMillis();
            String presenceValue = deviceId + ":" + now;
            long presenceTtl = jwtTokenProvider.getAccessTokenTtl() + 60; // TTL = AccessToken TTL + 缓冲时间
            redisOps.opsForValue().set(presenceKey, presenceValue, presenceTtl, TimeUnit.SECONDS);
        });
    }

    /**
     * 当前 epoch 秒，用于 lastVerifiedAt claim。
     */
    private long nowEpochSeconds() {
        return System.currentTimeMillis() / 1000;
    }

    /**
     * 将配置层 LoginMode 转换为领域层 LoginMode
     */
    private LoginMode convertLoginMode(LoginModeConfig.LoginMode configMode) {
        return switch (configMode) {
            case SINGLE -> LoginMode.SINGLE;
            case MAX -> LoginMode.MAX;
            case MULTI -> LoginMode.MULTI;
        };
    }
}
