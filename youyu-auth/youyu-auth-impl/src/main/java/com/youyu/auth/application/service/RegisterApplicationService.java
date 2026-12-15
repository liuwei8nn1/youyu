package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.dto.RegisterRequest;
import com.youyu.auth.api.dto.RegisterResponse;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.context.UserType;
import com.youyu.common.util.StringUtil;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.infrastructure.external.adapter.UserServiceAdapter;
import com.youyu.user.api.dto.CreateUserRequest;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.youyu.common.exception.ClientFaultException;

/**
 * 用户注册应用服务
 */
@Slf4j
@Service
public class RegisterApplicationService {

    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private UserServiceAdapter userServiceAdapter;

    /**
     * 用户注册
     *
     * @param request 注册请求
     * @return 注册响应
     */
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        Integer userType = UserType.CUSTOMER.getValue();
        log.info("用户注册，username: {}, userType: {}", request.getUsername(), userType);

        // 1. 自助注册只开放顾客：员工账号必须由管理端创建（要走商户归属校验），
        // 否则任何外部请求传 userType=2 就能给自己开一个员工账号。
        // 参数校验由 @CheckForm + RegisterRequest.validate() 完成。
        if (userIdentityRepository.existsByUsername(request.getUsername(), userType)) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_USERNAME_EXISTS,  request.getUsername());
        }
        // 手机号 / 邮箱的唯一约束在 user-service 的顾客表上，撞库抛 SQL 异常、出口就是 500。
        // 注册前先问一句，把「数据冲突」降级成用户能自己改的错误，别让前端看到「服务器内部错误」。
        if (userServiceAdapter.isPhoneTaken(request.getPhone(), userType)) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_PHONE_EXISTS);
        }
        if (StringUtil.notBlank(request.getEmail()) && userServiceAdapter.isEmailTaken(request.getEmail(), userType)) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_EMAIL_EXISTS);
        }

        // 3. 使用BCrypt加密密码
        String encryptedPassword = UserIdentity.encryptPassword(request.getPassword());

        // 4. 创建UserIdentity记录（save方法会回填ID）
        UserIdentity userIdentity = UserIdentity.create(
                null,
                request.getUsername(),
                encryptedPassword,
                UserType.of(userType)
        );
        userIdentityRepository.save(userIdentity);

        // 5. 顾客没有独立的业务主体，业务用户ID即自身身份ID；插入后回填
        userIdentity.bindUserId(userIdentity.getId());
        userIdentityRepository.update(userIdentity);

        Long identityId = userIdentity.getId();
        Long userId = userIdentity.getUserId();
        log.info("UserIdentity创建成功，identityId: {}, userId: {}", identityId, userId);

        // 6. 通过Feign调用user-service创建用户资料（根据userType创建customer/employee/platform_user）
        CreateUserRequest createUserRequest = new CreateUserRequest();
        createUserRequest.setUserId(identityId);
        createUserRequest.setUsername(request.getUsername());
        createUserRequest.setNickname(request.getNickname() != null ? request.getNickname() : request.getUsername());
        createUserRequest.setPhone(request.getPhone());
        createUserRequest.setEmail(request.getEmail());
        createUserRequest.setUserType(userType);

        Long createdUserId = userServiceAdapter.createUser(createUserRequest);
        log.info("用户资料和默认角色分配成功，userId: {}", createdUserId);

        log.info("用户注册成功，userId: {}, username: {}", userId, request.getUsername());

        return RegisterResponse.builder()
                .userId(userId)
                .username(request.getUsername())
                .build();
    }
}
