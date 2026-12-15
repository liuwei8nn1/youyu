package com.youyu.user.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.context.UserType;
import com.youyu.user.api.dto.CreateUserRequest;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.command.UpdateProfileCmd;
import com.youyu.user.domain.model.Customer;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.repository.CustomerRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.annotation.Resource;
import com.youyu.common.exception.ClientFaultException;

/**
 * 用户创建应用服务
 * <p>
 * 只服务 C 端顾客注册。员工账号由 {@code EmployeeApplicationService#createEmployee} 负责：
 * 员工要先落 {@code yy_employee} 拿自增主键，再用它作为 userId 创建身份，时序与顾客相反。
 */
@Slf4j
@Service
public class UserCreateApplicationService {

    @Resource
    private CustomerRepository customerRepository;
    @Resource
    private UserProfileRepository userProfileRepository;
    /**
     * 创建用户（根据userType创建对应的资料表和user_profile）
     *
     * @param request 创建用户请求
     * @return 用户ID
     */
    @Transactional
    public Long createUser(CreateUserRequest request) {
        log.info("创建用户，username: {}, userType: {}", request.getUsername(), request.getUserType());

        UserType userType = UserType.of(request.getUserType());

        // 员工不能走这里：外部注册只允许顾客，自注册员工是提权漏洞
        if (UserType.CUSTOMER != userType) {
            throw ClientFaultException.of(UserI18nKey.USER_TYPE_UNSUPPORTED,  userType);
        }

        // 1. 检查唯一性并创建顾客资料记录
        createCustomer(request);

        // 2. 创建user_profile记录（通用用户资料）
        UserProfile profile = UserProfile.create(
                request.getUserId(),
                request.getUsername(),
                request.getNickname(),
                request.getPhone()
        );
        profile.updateProfile(UpdateProfileCmd.builder()
                .nickname(request.getNickname())
                .email(request.getEmail())
                .phone(request.getPhone())
                .gender(0)
                .build());
        userProfileRepository.save(profile);
        log.info("UserProfile创建成功，userId: {}", request.getUserId());

        return request.getUserId();
    }

    /**
     * 创建外部顾客资料
     */
    private void createCustomer(CreateUserRequest request) {
        // 检查唯一性
        if (customerRepository.existsByUsername(request.getUsername())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_USERNAME_EXISTS,  request.getUsername());
        }
        if (request.getPhone() != null && !request.getPhone().isEmpty()) {
            if (customerRepository.existsByPhone(request.getPhone())) {
                throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_PHONE_REGISTERED,  request.getPhone());
            }
        }
        if (request.getEmail() != null && !request.getEmail().isEmpty()) {
            if (customerRepository.existsByEmail(request.getEmail())) {
                throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_EMAIL_REGISTERED,  request.getEmail());
            }
        }

        // 创建customer记录
        Customer customer = Customer.create(
                request.getUserId(),
                request.getUsername(),
                request.getPhone(),
                request.getEmail()
        );
        customerRepository.save(customer);
        log.info("Customer创建成功，userId: {}", request.getUserId());
    }
}
