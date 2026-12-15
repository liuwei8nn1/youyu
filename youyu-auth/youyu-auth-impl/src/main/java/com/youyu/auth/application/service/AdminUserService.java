package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.UserDevice;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserDeviceRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.infrastructure.persistence.redis.AuthRedisService;
import com.youyu.common.validator.PasswordPolicy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 账号状态管理服务
 * <p>
 * 只处理「登录凭证」这一侧的状态（禁用标记 + 在线设备），
 * 员工档案侧的 {@code status} 由 user 服务自己维护。
 * 调用方是 user 服务（内部接口），user 服务负责商户归属校验。
 */
@Slf4j
@Service
public class AdminUserService {

    @Resource
    private AuthRedisService authRedisService;
    @Resource
    private UserDeviceRepository userDeviceRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private PasswordHistoryService passwordHistoryService;

    /**
     * 禁用账号：落库 enabled=false + 打禁用标记 + 踢掉全部在线设备
     * <p>
     * {@code yy_user_identity.enabled} 是登录态的唯一权威依据：Redis 禁用标记只是
     * 网关/登录的快速通道，不落库的话 Redis 数据丢失后被禁用的账号又能登录。
     * 重复禁用是幂等的（已禁用时不重复落库），内部接口允许调用方重试。
     *
     * @param identityId 用户身份ID
     * @param reason     禁用原因
     */
    @Transactional
    public void disableUser(Long identityId, String reason) {
        UserIdentity identity = getIdentity(identityId);
        log.info("禁用账号，identityId: {}, reason: {}", identityId, reason);

        if (identity.isActive()) {
            identity.disable();
            userIdentityRepository.update(identity);
        }
        authRedisService.disableUser(identityId, identity.getUserType(), reason);
        logoutAllDevices(identityId, identity.getUserType());

        log.info("账号禁用成功，identityId: {}", identityId);
    }

    /**
     * 解除禁用：落库 enabled=true + 清除禁用标记（不清设备，用户需要重新登录）
     *
     * @param identityId 用户身份ID
     */
    @Transactional
    public void enableUser(Long identityId) {
        UserIdentity identity = getIdentity(identityId);
        log.info("解除账号禁用，identityId: {}", identityId);

        if (!identity.isActive()) {
            identity.enable();
            userIdentityRepository.update(identity);
        }
        authRedisService.enableUser(identityId, identity.getUserType());

        log.info("账号解除禁用成功，identityId: {}", identityId);
    }

    /**
     * 重置密码（管理员操作，不校验原密码），并踢掉全部在线设备
     * <p>
     * 重置后强制用户下次登录先改密码（{@code must_change_password=true}）。
     * 「不能复用最近 N 次密码」的策略<b>不适用于管理员重置</b>：
     * 管理员很可能就是把密码恢复成统一初始值，硬拦会让重置流程走不通。
     * 但被替换掉的旧密文仍会记入历史，本人后续改密时照样受复用策略约束。
     *
     * @param identityId  用户身份ID
     * @param newPassword 新密码（明文）
     */
    @Transactional
    public void resetPassword(Long identityId, String newPassword) {
        PasswordPolicy.validate(newPassword);
        UserIdentity identity = getIdentity(identityId);
        String oldEncodedPassword = identity.getPassword();
        identity.resetPasswordByAdmin(UserIdentity.encryptPassword(newPassword));
        passwordHistoryService.recordReplaced(identityId, oldEncodedPassword);
        userIdentityRepository.update(identity);
        logoutAllDevices(identityId, identity.getUserType());

        log.info("重置密码成功，identityId: {}, 已置强制改密标记", identityId);
    }

    /**
     * 删除身份（创建员工失败时的补偿动作）
     *
     * @param identityId 用户身份ID
     */
    @Transactional
    public void deleteIdentity(Long identityId) {
        UserIdentity identity = userIdentityRepository.findById(identityId).orElse(null);
        if (identity == null) {
            log.warn("待删除的身份不存在，忽略，identityId: {}", identityId);
            return;
        }
        logoutAllDevices(identityId, identity.getUserType());
        authRedisService.enableUser(identityId, identity.getUserType());
        userIdentityRepository.delete(identityId);

        log.info("删除身份成功，identityId: {}", identityId);
    }

    private UserIdentity getIdentity(Long identityId) {
        AssertParam.assertNotNull(identityId, AuthI18nKey.AUTH_IDENTITY_ID_REQUIRED);
        return userIdentityRepository.findById(identityId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_IDENTITY_NOT_FOUND, identityId));
    }

    /**
     * 退出用户所有设备
     */
    private void logoutAllDevices(Long identityId, Integer userType) {
        List<UserDevice> onlineDevices = userDeviceRepository.findOnlineByIdentityId(identityId);
        if (onlineDevices.isEmpty()) {
            return;
        }

        List<Long> deviceIds = onlineDevices.stream().map(UserDevice::getId).toList();
        authRedisService.batchMarkDeviceOffline(identityId, userType, deviceIds);

        for (UserDevice device : onlineDevices) {
            userDeviceRepository.markOffline(identityId, userType, device.getId());
        }

        log.info("退出用户所有设备成功，identityId: {}, count: {}", identityId, onlineDevices.size());
    }
}
