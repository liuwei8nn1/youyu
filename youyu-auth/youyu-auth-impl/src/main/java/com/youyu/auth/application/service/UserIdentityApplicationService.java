package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.common.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 用户身份应用服务
 */
@Slf4j
@Service
public class UserIdentityApplicationService {

    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private PasswordHistoryService passwordHistoryService;

    /**
     * 创建用户身份
     *
     * @param request 创建请求
     * @return 创建结果
     */
    @Transactional
    public CreateUserIdentityResponse createUserIdentity(CreateUserIdentityRequest request) {
        log.info("开始创建用户身份，userId: {}, username: {}, userType: {}",
                request.getUserId(), request.getUsername(), request.getUserType());

        // 1. 检查用户名唯一性
        if (userIdentityRepository.existsByUsername(request.getUsername(), request.getUserType())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_USERNAME_EXISTS,  request.getUsername());
        }

        // 2. 加密密码
        String encryptedPassword = UserIdentity.encryptPassword(request.getPassword());

        // 3. 创建 UserIdentity（领域层）
        UserIdentity userIdentity = UserIdentity.create(
                request.getUserId(),
                request.getUsername(),
                encryptedPassword,
                UserType.of(request.getUserType()),
                request.getMerchantId()
        );
        
        // 4. 设置启用状态
        if (request.getEnabled() != null) {
            userIdentity.setEnabled(request.getEnabled());
        }

        // 5. 初始密码由管理员设定 → 首次登录必须改掉（同时也进网关的拦截白名单）
        userIdentity.markMustChangePassword();

        // 6. 保存
        userIdentityRepository.save(userIdentity);

        log.info("用户身份创建成功，identityId: {}", userIdentity.getId());

        return CreateUserIdentityResponse.builder()
                .identityId(userIdentity.getId())
                .username(request.getUsername())
                .build();
    }

    /**
     * 员工账号创建（幂等）：为 user 服务传来的 {@code employeeId} 建身份，已存在则直接返回其 id
     * <p>
     * 与 {@link #createUserIdentity} 的两点区别：
     * <ol>
     *   <li><b>密码已是 BCrypt 密文</b>：user 侧先加密再发 MQ，明文不进 Stream（条目不会因消费而删除）</li>
     *   <li><b>按 userId 幂等</b>：消息是「至少一次」语义，重复投递必须收敛到同一个 identityId。
     *       先查后插覆盖顺序重投；并发重投由 {@code uk_user_id_user_type_delete_time} 抛
     *       {@code DuplicateKeyException}，框架重试时查到已存在直接返回——两条路都收敛。</li>
     * </ol>
     *
     * @param employeeId   员工ID，即 {@code yy_user_identity.user_id}
     * @param username     登录名
     * @param passwordHash BCrypt 密文
     * @param enabled      初始启用状态，null 视为启用
     * @param merchantId   员工所属商户ID（0=平台），角色归属校验需要
     * @return 身份ID（新建或已存在的）
     */
    @Transactional
    public Long createOrGetStaffIdentity(Long employeeId, String username, String passwordHash,
                                         Boolean enabled, Long merchantId) {
        return userIdentityRepository.findByUserIdAndType(employeeId, UserType.STAFF.getValue())
                .map(UserIdentity::getId)
                .orElseGet(() -> {
                    if (userIdentityRepository.existsByUsername(username, UserType.STAFF.getValue())) {
                        throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_USERNAME_EXISTS,  username);
                    }
                    UserIdentity identity = UserIdentity.create(employeeId, username, passwordHash,
                            UserType.STAFF, merchantId);
                    if (enabled != null) {
                        identity.setEnabled(enabled);
                    }
                    // 初始密码由管理员设定，首次登录必须改掉
                    identity.markMustChangePassword();
                    userIdentityRepository.save(identity);
                    log.info("员工身份创建成功，employeeId: {}, merchantId: {}, identityId: {}",
                            employeeId, merchantId, identity.getId());
                    return identity.getId();
                });
    }

    /**
     * 修改密码（本人操作，需要原密码）
     * <p>
     * 顺序：先校验新密码未被复用 → 再验证原密码并加密 → 最后把旧密文记进历史。
     * 「记录旧密文」必须发生在改密码之前，否则拿到的已经是新密码。
     *
     * @param identityId 用户身份ID
     * @param oldPassword 原密码（明文）
     * @param newPassword 新密码（明文）
     */
    @Transactional
    public void changePassword(Long identityId, String oldPassword, String newPassword) {
        log.info("开始修改密码，identityId: {}", identityId);

        // 1. 查询用户身份
        UserIdentity userIdentity = userIdentityRepository.findById(identityId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_USER_NOT_FOUND));

        // 2. 验证用户状态
        if (!userIdentity.isActive()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_IDENTITY_DISABLED);
        }

        // 3. 禁止复用当前密码 / 最近 N 次历史密码
        String oldEncodedPassword = userIdentity.getPassword();
        passwordHistoryService.assertNotReused(identityId, oldEncodedPassword, newPassword);

        // 4. 修改密码（领域层处理原密码校验 + 强度校验 + 加密，并清除强制改密标记）
        userIdentity.changePasswordWithVerification(oldPassword, newPassword);

        // 5. 旧密文入库，供后续复用判定
        passwordHistoryService.recordReplaced(identityId, oldEncodedPassword);

        // 6. 保存
        userIdentityRepository.update(userIdentity);

        log.info("密码修改成功，identityId: {}", identityId);
    }
}
