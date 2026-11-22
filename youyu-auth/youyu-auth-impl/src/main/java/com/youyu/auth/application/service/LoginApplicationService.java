package com.youyu.auth.application.service;

import com.youyu.auth.api.model.AuthRedisKey;
import com.youyu.auth.application.dto.*;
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
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.framework.context.UserInfo;
import com.youyu.user.api.dto.UserLoginInfo;
import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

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

    private final LoginPolicyDomainService loginPolicyDomainService = new LoginPolicyDomainService();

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

        // 根据登录类型查询用户信息（调用 user ）
        UserLoginInfo userInfo = queryUserByLoginType(request);
        String username = userInfo.getUsername();

        // 获取用户类型（从请求中获取，如果未提供则默认为普通用户）
        Integer userType = request.getUserType() != null ? request.getUserType() : 1; // 默认 user

        // 查询用户身份：user 服务按用户名/手机号/邮箱查到的就是身份ID，直接按主键取
        UserIdentity userIdentity = I18N.assertNotNull(
                userIdentityRepository.findById(userInfo.getIdentityId())
                        .filter(identity -> Objects.equals(identity.getUserType(), userType))
                        .orElse(null),
                BaseI18nKey.COMMON_NOT_FOUND);

        // 获取用户身份ID (sid) 与业务用户ID（员工=employeeId，顾客=身份ID自身）
        Long userIdentityId = userIdentity.getId();
        Long userId = userIdentity.getUserId();

        // 验证用户状态
        if (!userIdentity.isActive()) {
            throw new RuntimeException("用户已被禁用");
        }

        // 验证密码（仅用户名登录需要）
        if ("USERNAME".equals(request.getLoginType())) {
            if (!userIdentity.verifyPassword(request.getPassword(), userIdentity.getPassword())) {
                throw new RuntimeException("用户名或密码错误");
            }
        }
        // TODO: 手机号/邮箱登录需要验证验证码

        // 检查用户是否被禁用（Redis），禁用标记按身份维度存
        if (authRedisService.isUserDisabled(userIdentityId, userType)) {
            throw new RuntimeException("账号已被禁用：" + authRedisService.getDisableReason(userIdentityId, userType));
        }

        // 加载用户角色（写入 Token，前端据此控制菜单显隐）
        List<String> roleList = loadRoleCodes(userIdentityId);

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
            currDevice = UserDevice.create(userIdentityId, request.getDeviceUniqueId(), ip, userAgent);
            userDeviceRepository.save(currDevice);
        } else {
            // 已有设备，更新信息
            currDevice.updateLoginInfo(ip, userAgent);
            userDeviceRepository.update(currDevice);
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
        // 下游服务据此强制商户数据边界（平台员工 merchantId 为 null，不受约束）
        UserInfo tokenUserInfo = UserInfo.builder()
                .sid(userIdentityId)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(StringUtil.join(roleList, t -> t))
                .deviceId(deviceId)
                .merchantId(userInfo.getMerchantId())
                .isOwner(Boolean.TRUE.equals(userInfo.getOwner()))
                .build();
        String accessToken = jwtTokenProvider.generateAccessToken(tokenUserInfo);
        String refreshToken = jwtTokenProvider.generateRefreshToken(tokenUserInfo);

        log.info("用户登录成功，userId: {}, userType: {}, merchantId: {}, isOwner: {}, deviceUniqueId: {}, deviceId: {}",
                userId, userType, userInfo.getMerchantId(), userInfo.getOwner(),
                request.getDeviceUniqueId(), deviceId);

        // 返回登录响应
        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(roleList)
                .build();
    }

    /**
     * 加载用户角色编码列表
     *
     * @param userIdentityId 用户身份ID
     * @return 角色编码列表，无角色时返回空列表
     */
    private List<String> loadRoleCodes(Long userIdentityId) {
        List<UserRole> userRoles = userRoleRepository.findByUserIdentityId(userIdentityId);
        if (CollectionUtil.isEmpty(userRoles)) {
            return Collections.emptyList();
        }
        List<Long> roleIds = CollectionUtil.toList(userRoles, UserRole::getRoleId);
        List<Role> roles = roleRepository.findByIds(roleIds);
        return CollectionUtil.toList(roles, Role::getRoleCode);
    }

    /**
     * 根据登录类型查询用户信息
     */
    private UserLoginInfo queryUserByLoginType(LoginRequest request) {
        String loginType = request.getLoginType();
        String credential = request.getCredential();
        Integer userType = request.getUserType() != null ? request.getUserType() : 1; // 默认 user

        return switch (loginType) {
            case "USERNAME" -> I18N.assertNotNull(userServiceAdapter.findByUsername(credential, userType).orElse(null),
                    BaseI18nKey.COMMON_NOT_FOUND);
            case "PHONE" -> I18N.assertNotNull(userServiceAdapter.findByPhone(credential, userType).orElse(null),
                    BaseI18nKey.COMMON_NOT_FOUND);
            case "EMAIL" -> I18N.assertNotNull(userServiceAdapter.findByEmail(credential, userType).orElse(null),
                    BaseI18nKey.COMMON_NOT_FOUND);
            default -> throw new IllegalArgumentException(I18N.msg(BaseI18nKey.COMMON_INVALID_PARAM));
        };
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
        Claims claims = jwtTokenProvider.validateToken(refreshToken);
        UserInfo userInfo = jwtTokenProvider.getUserInfo(claims);
        Long userIdentityId = userInfo.getSid();  // 从 Token 中解析 sid
        Long deviceId = userInfo.getDeviceId(); // 从 Token 中解析 deviceId
        Long userId = userInfo.getUserId();
        Integer userType = userInfo.getUserType();
        String username = userInfo.getUsername();

        log.info("刷新Token，userId: {}, deviceId: {}", userId, deviceId);

        // 2. 检查用户是否被禁用
        if (authRedisService.isUserDisabled(userIdentityId, userType)) {
            throw new RuntimeException("账号已被禁用");
        }

        // 3. 检查设备是否在线（使用 deviceId，Long类型）
        if (!authRedisService.isDeviceOnline(userIdentityId, userType, deviceId)) {
            throw new RuntimeException("设备未登录或已被踢下线");
        }

        // 4. 角色直接从 Token 中带出，不额外查库（角色变更在 Token 过期后生效）
        List<String> roleList = userInfo.getRoleList();

        // 5. 生成新的 Access Token
        // 沿用 Token 中的 merchantId / isOwner；若用户归属已变更，最迟在 Token 过期后生效
        UserInfo tokenUserInfo = UserInfo.builder()
                .sid(userIdentityId)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(StringUtil.join(roleList, t -> t))
                .deviceId(deviceId)
                .merchantId(userInfo.getMerchantId())
                .isOwner(userInfo.getIsOwner())
                .build();
        String newAccessToken = jwtTokenProvider.generateAccessToken(tokenUserInfo);

        // 6. 生成新的 Refresh Token（滚动刷新）
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(tokenUserInfo);

        // 7. 更新在线状态（利用 Token 刷新机制，每15分钟更新一次）
        authRedisService.updatePresence(userIdentityId, userType, deviceId);

        log.info("Token刷新成功，userId: {}, deviceId: {}", userId, deviceId);

        return RefreshTokenResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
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
