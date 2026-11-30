package com.youyu.auth.application.service;

import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.common.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
            throw new IllegalArgumentException("用户名已存在: " + request.getUsername());
        }

        // 2. 加密密码
        String encryptedPassword = UserIdentity.encryptPassword(request.getPassword());

        // 3. 创建 UserIdentity（领域层）
        UserIdentity userIdentity = UserIdentity.create(
                request.getUserId(),
                request.getUsername(),
                encryptedPassword,
                UserType.of(request.getUserType())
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
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));

        // 2. 验证用户状态
        if (!userIdentity.isActive()) {
            throw new IllegalArgumentException("用户已被禁用");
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
