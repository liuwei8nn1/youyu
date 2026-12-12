package com.youyu.user.application.service;

import java.util.Optional;

import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.user.api.dto.AddressDTO;
import com.youyu.user.api.dto.UserLoginInfo;
import com.youyu.user.application.converter.UserQueryConverter;
import com.youyu.user.application.dto.UserQueryRequest;
import com.youyu.user.application.export.UserProfileExportProvider;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.model.Address;
import com.youyu.user.domain.repository.AddressRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;

/**
 * 用户查询应用服务
 * 供 auth-service 调用，用于登录时查询用户信息
 * <p>
 * 登录链路是系统级查询：auth 经 Feign 调入时线程没有登录上下文，
 * 而员工表受商户边界约束，所以三个 findByXxx 统一用
 * {@link MerchantContextHolder#callWithoutTenantScope} 显式声明平台身份。
 */
@Slf4j
@Service
public class UserQueryApplicationService {

    @Resource
    private UserProfileRepository userProfileRepository;
    @Resource
    private AddressRepository addressRepository;
    @Resource
    private EmployeeRepository employeeRepository;
    /**
     * 根据用户名查询用户登录信息，不存在返回 null
     *
     * @param username 用户名
     * @param userType 用户类型（员工需带出商户归属）
     */
    @Nullable
    public UserLoginInfo findByUsername(String username, Integer userType) {
        log.debug("根据用户名查询用户: {}, userType: {}", username, userType);
        return MerchantContextHolder.callWithoutTenantScope(() -> {
            UserProfile profile = userProfileRepository.findByUsername(username);
            return profile == null ? null : convertToLoginInfo(profile, userType);
        });
    }

    /**
     * 根据手机号查询用户登录信息，不存在返回 null
     *
     * @param phone    手机号
     * @param userType 用户类型
     */
    @Nullable
    public UserLoginInfo findByPhone(String phone, Integer userType) {
        log.debug("根据手机号查询用户: {}, userType: {}", phone, userType);
        return MerchantContextHolder.callWithoutTenantScope(() -> {
            UserProfile profile = userProfileRepository.findByPhone(phone);
            return profile == null ? null : convertToLoginInfo(profile, userType);
        });
    }

    /**
     * 根据邮箱查询用户登录信息，不存在返回 null
     *
     * @param email    邮箱
     * @param userType 用户类型
     */
    @Nullable
    public UserLoginInfo findByEmail(String email, Integer userType) {
        log.debug("根据邮箱查询用户: {}, userType: {}", email, userType);
        return MerchantContextHolder.callWithoutTenantScope(() -> {
            UserProfile profile = userProfileRepository.findByEmail(email);
            return profile == null ? null : convertToLoginInfo(profile, userType);
        });
    }

    /**
     * 查询用户的默认收货地址
     *
     * @param userId 用户ID
     * @return 默认地址 DTO，如果不存在则返回 Optional.empty()
     */
    public Optional<AddressDTO> findDefaultAddress(Long userId) {
        log.debug("查询用户默认收货地址: {}", userId);
        return addressRepository.findDefaultByUserId(userId)
                .map(this::convertToAddressDTO);
    }

    /** 查询指定用户拥有的地址，供普通订单和秒杀在提交时固定快照。 */
    public Optional<AddressDTO> findAddress(Long userId, Long addressId) {
        return addressRepository.findById(addressId)
                .filter(address -> address.getUserId().equals(userId))
                .map(this::convertToAddressDTO);
    }

    /**
     * 转换为登录信息 DTO
     * <p>
     * 员工额外带出商户归属（{@code merchantId} / {@code owner} / {@code deptId}），
     * auth 服务据此写入 JWT，网关再透传给下游服务作为数据边界。
     */
    private UserLoginInfo convertToLoginInfo(UserProfile profile, Integer userType) {
        UserLoginInfo.UserLoginInfoBuilder builder = UserLoginInfo.builder()
                .identityId(profile.getIdentityId())
                .username(profile.getUsername())
                .phone(profile.getPhone())
                .email(profile.getEmail())
                .status(1); // 默认正常状态，实际应该从 auth-service 获取

        if (UserType.STAFF == UserType.of(userType)) {
            Employee employee = employeeRepository.findByIdentityId(profile.getIdentityId()).orElse(null);
            if (employee != null) {
                builder.merchantId(employee.getMerchantId())
                        .owner(employee.isOwnerAccount())
                        .deptId(employee.getDeptId());
            }
        }
        return builder.build();
    }

    /**
     * 转换为地址 DTO
     */
    private AddressDTO convertToAddressDTO(Address address) {
        AddressDTO dto = new AddressDTO();
        dto.setAddressId(address.getId());
        dto.setUserId(address.getUserId());
        dto.setReceiverName(address.getReceiverName());
        dto.setReceiverPhone(address.getReceiverPhone());
        dto.setProvince(address.getProvince());
        dto.setCity(address.getCity());
        dto.setDistrict(address.getDistrict());
        dto.setDetailAddress(address.getDetailAddress());
        dto.setZipCode(address.getZipCode());
        dto.setIsDefault(address.getIsDefault() == 1);
        return dto;
    }

	public Page<UserProfile> list(Page<Object> page, UserQueryRequest request) {
		return userProfileRepository.list(page, UserQueryConverter.INSTANCE.toQuery(request));
	}

	/**
	 * 创建用户导出数据源（导出请求由框架代管分批取数）。
	 */
	public UserProfileExportProvider newExportProvider(UserQueryRequest request) {
		return new UserProfileExportProvider(
				UserQueryConverter.INSTANCE.toQuery(request), userProfileRepository);
	}

}
