package com.youyu.user.application.service;

import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.api.file.dto.FileUrlBatchRequest;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.model.Result;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.common.context.UserType;
import com.youyu.user.api.constant.UserErrorCode;
import com.youyu.user.api.dto.UserProfileCreateRequest;
import com.youyu.user.application.converter.AddressRequestConverter;
import com.youyu.user.application.converter.UserProfileRequestConverter;
import com.youyu.user.application.dto.AddAddressRequest;
import com.youyu.user.application.dto.SaveUserProfileRequest;
import com.youyu.user.application.dto.UpdateAddressRequest;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.command.CreateAddressCmd;
import com.youyu.user.domain.command.UpdateProfileCmd;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.model.Address;
import com.youyu.user.domain.model.*;
import com.youyu.user.domain.model.Customer;
import com.youyu.user.domain.repository.AddressRepository;
import com.youyu.user.interfaces.converter.AddressConverter;
import com.youyu.user.interfaces.converter.UserProfileConverter;
import com.youyu.user.interfaces.vo.AddressVO;
import com.youyu.user.interfaces.vo.UserProfileVO;
import com.youyu.user.domain.repository.CustomerRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.AssertBusiness;

@Slf4j
@Service
public class UserProfileApplicationService {

    /**
     * 内置头像前缀：{@code builtin:default} 这类值指向前端内置资源，不是 fileId。
     * <p>
     * 用前缀而不是「约定几个特殊字符串」，是为了让归属校验只对真正的 fileId 生效，
     * 同时**不给任意 URL 开门** —— 如果允许直接把头像存成外部 URL，
     * 前端 {@code <img src>} 会去加载第三方地址，等于把用户 IP / Referer 送给对方。
     */
    private static final String BUILTIN_AVATAR_PREFIX = "builtin:";

    /** 文件访问地址缓存：签名默认 1 小时，缓存窗口留足余量。 */
    private static final String FILE_URL_CACHE_PREFIX = "file:url:v1:";
    private static final Duration FILE_URL_CACHE_TTL = Duration.ofMinutes(25);

    @Resource
    private UserProfileRepository userProfileRepository;
    @Resource
    private AddressRepository addressRepository;
    @Resource
    private CustomerRepository customerRepository;
    @Resource
    private EmployeeRepository employeeRepository;
    @Resource
    private FileFeignClient fileFeignClient;
    @Resource
    private UserSummaryApplicationService userSummaryApplicationService;
    /**
     * 允许的内置头像编码（逗号分隔），默认只有 {@code default}。
     * <p>
     * 白名单而非"任意 code 都放行"：否则这个字段又变回一个可存放任意字符串的口子。
     */
    @Value("${youyu.user.avatar.builtin-codes:default}")
    private String builtinAvatarCodes;

    /**
     * 注册外部顾客（同时创建customer和user_profile）
     *
     * @param request 注册请求
     * @return 用户ID
     */
    @Transactional
    public Long registerCustomer(UserProfileCreateRequest request) {
        // 1. 创建customer记录
        Customer customer = Customer.create(
                request.getUserId(),
                request.getUsername(),
                request.getPhone(),
                request.getEmail()
        );
        customerRepository.save(customer);

        // 2. 创建user_profile记录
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

        return request.getUserId();
    }

    /**
     * 检查用户名是否存在（根据用户类型查询对应的表）
     */
    public boolean existsByUsername(String username, Integer userType) {
        UserType type = UserType.of(userType);
        return switch (type) {
            case CUSTOMER -> customerRepository.existsByUsername(username);
            // 平台员工与商户员工共用 employee 表
            case STAFF -> employeeRepository.existsByUsername(username);
            default -> false;
        };
    }

    /**
     * 检查手机号是否存在（根据用户类型查询对应的表）
     */
    public boolean existsByPhone(String phone, Integer userType) {
        if (phone == null || phone.isEmpty()) {
            return false;
        }
        UserType type = UserType.of(userType);
        return switch (type) {
            case UNKNOWN -> throw ClientFaultException.of(UserI18nKey.USER_TYPE_UNKNOWN);
            case CUSTOMER -> customerRepository.existsByPhone(phone);
            case STAFF -> employeeRepository.existsByPhone(phone);
        };
    }

    /**
     * 检查邮箱是否存在（根据用户类型查询对应的表）
     */
    public boolean existsByEmail(String email, Integer userType) {
        if (email == null || email.isEmpty()) {
            return false;
        }
        UserType type = UserType.of(userType);
        return switch (type) {
	        case UNKNOWN -> throw ClientFaultException.of(UserI18nKey.USER_TYPE_UNKNOWN);
	        case CUSTOMER -> customerRepository.existsByEmail(email);
            case STAFF -> employeeRepository.existsByEmail(email);
        };
    }

    /**
     * 获取用户资料，不存在返回 null
     */
    @Nullable
    public UserProfileVO getUserProfile(Long identityId) {
        UserProfile profile = userProfileRepository.findByIdentityId(identityId);
        if (profile == null) {
            return null;
        }
        UserProfileVO vo = UserProfileConverter.INSTANCE.toVO(profile);
        // avatar 落库存的是 fileId（文件服务的主键），返回前端前换成带有效期的访问地址；
        // 同时保留原始 fileId，供前端重新提交时回传（URL 会过期，不能写回库）
        vo.setAvatarFileId(profile.getAvatar());
        vo.setAvatar(resolveAvatarUrl(profile.getAvatar()));
        return vo;
    }

    /**
     * 把存的 avatar 换成前端可直接用的值。
     * <p>
     * 三种来源分别处理：
     * <ul>
     *   <li>{@code builtin:xxx}：<b>原样返回</b>。内置头像是前端本地资源，服务端不知道它的
     *       部署路径，硬拼一个 URL 只会在换前端部署时全部失效；</li>
     *   <li>纯数字：当作 fileId，换成带有效期的访问地址；</li>
     *   <li>其他（空、历史脏值）：返回 {@code null}，前端显示默认头像。</li>
     * </ul>
     * 容错策略：换取失败（文件已删、basics 不可用）也返回 {@code null} ——
     * 不能因为头像取不到就让整个资料接口 500。
     */
    private String resolveAvatarUrl(String avatar) {
        if (!StringUtils.hasText(avatar)) {
            return null;
        }
        if (avatar.startsWith(BUILTIN_AVATAR_PREFIX)) {
            return avatar;
        }
        if (!avatar.chars().allMatch(Character::isDigit)) {
            return null;
        }
        String cacheKey = FILE_URL_CACHE_PREFIX + avatar;
        String cached = RedisUtil.opsForValue().get(cacheKey);
        if (cached != null) {
            return cached;
        }
        try {
            FileUrlBatchRequest request = new FileUrlBatchRequest();
            request.setFileIds(List.of(avatar));
            Result<List<FileUrlVO>> result = fileFeignClient.urls(request);
            if (result == null || !result.isSuccess() || result.getData() == null
                    || result.getData().isEmpty()) {
                return null;
            }
            String url = result.getData().get(0).getUrl();
            if (url != null) {
                // TTL 必须短于签名有效期（默认 1 小时），否则会把过期地址发给前端
                RedisUtil.opsForValue().set(cacheKey, url, FILE_URL_CACHE_TTL);
            }
            return url;
        } catch (Exception e) {
            log.warn("头像地址换取失败: avatar={}", avatar, e);
            return null;
        }
    }

    /**
     * 创建或更新用户资料
     * <p>
     * 头像是「存 fileId」的字段，写入前必须校验归属 —— 详见 {@link #normalizeAvatar}。
     *
     * @param userId 当前登录用户ID（与文件的 {@code owner_user_id} 同一口径，用于头像归属校验）
     */
    @Transactional
    public void saveOrUpdateUserProfile(SaveUserProfileRequest request) {
        Long identityId = UserContextHolder.requireSid();
        Long userId = UserContextHolder.requireUserId();
        String safeAvatar = normalizeAvatar(request.getAvatar(), userId);
        UpdateProfileCmd cmd = UserProfileRequestConverter.INSTANCE.toUpdateCmd(request)
                .toBuilder().avatar(safeAvatar).build();
        UserProfile existing = userProfileRepository.findByIdentityId(identityId);

        if (existing != null) {
            existing.updateProfile(cmd);
            userProfileRepository.update(existing);
        } else {
            // TODO: username 应该从 auth-service 获取，这里暂时使用 identityId
            String username = "user" + identityId;
            UserProfile profile = UserProfile.create(identityId, username, request.getNickname(), request.getPhone());
            profile.updateProfile(cmd);
            userProfileRepository.save(profile);
        }
        // 摘要缓存（用户名/昵称/头像）随之失效
        userSummaryApplicationService.evict(identityId);
    }

    /**
     * 归一化并校验头像字段。
     * <p>
     * 只接受三类值：
     * <ol>
     *   <li><b>空</b>：清除头像，前端显示内置默认图 —— 这是「系统默认头像」最省事的表达，
     *       不用在库里塞一个假 fileId；</li>
     *   <li><b>{@code builtin:xxx}</b>：内置头像，编码必须在白名单内（默认只有 {@code default}）；</li>
     *   <li><b>纯数字</b>：文件服务的 fileId，<b>必须属于当前用户</b>。</li>
     * </ol>
     * <p>
     * <b>为什么必须校验归属</b>：签名只能证明「请求是你发的」，证明不了「这个 fileId 是你的」。
     * 不校验的话，任何人把自己的头像设成别人的 fileId，就能通过读资料接口持续拿到
     * 别人文件的下载地址（雪花 ID 可枚举，不能指望"猜不到"）。
     * <p>
     * <b>为什么 owner 为空的文件也要拒绝</b>：{@code owner_user_id} 为空的是系统导出产物
     * （用户列表报表之类），让它"无主可用"等于把报表变成公开文件。
     */
    private String normalizeAvatar(String avatar, Long userId) {
        if (!StringUtils.hasText(avatar)) {
            return null;
        }
        String value = avatar.trim();
        if (value.startsWith(BUILTIN_AVATAR_PREFIX)) {
            String code = value.substring(BUILTIN_AVATAR_PREFIX.length());
            if (!builtinCodes().contains(code)) {
                throw BusinessFaultException.of(UserErrorCode.USER_AVATAR_INVALID,  code);
            }
            return value;
        }
        if (!value.chars().allMatch(Character::isDigit)) {
            // 既不是内置头像也不是 fileId：拒绝，避免它变成"存任意 URL"的口子
            throw BusinessFaultException.withKey(UserErrorCode.USER_AVATAR_INVALID, UserI18nKey.USER_AVATAR_FORMAT_UNSUPPORTED);
        }
        if (!isOwnedBy(value, userId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.USER_AVATAR_NOT_FOUND);
        }
        return value;
    }

    /**
     * 调文件服务校验 fileId 归属。
     * <p>
     * <b>失败即拒绝（fail closed）</b>：文件服务不可用时不能"先放过去"，
     * 那样越权校验就形同虚设。
     */
    private boolean isOwnedBy(String fileId, Long userId) {
        if (userId == null) {
            return false;
        }
        FileOwnershipRequest request = new FileOwnershipRequest();
        request.setFileIds(List.of(fileId));
        request.setOwnerUserId(userId);
        Result<List<String>> result;
        try {
            result = fileFeignClient.owned(request);
        } catch (RuntimeException e) {
            // 网络/超时也按失败处理，不能让异常穿成 500 让用户以为是自己填错了
            log.warn("头像归属校验调用失败: fileId={}", fileId, e);
            throw BusinessFaultException.of(UserI18nKey.USER_AVATAR_VERIFY_FAILED);
        }
        AssertBusiness.assertTrue(result != null && result.isSuccess(), UserI18nKey.USER_AVATAR_VERIFY_FAILED);
        return result.getData() != null && result.getData().contains(fileId);
    }

    private Set<String> builtinCodes() {
        if (!StringUtils.hasText(builtinAvatarCodes)) {
            return Set.of();
        }
        Set<String> codes = new LinkedHashSet<>();
        Arrays.stream(builtinAvatarCodes.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .forEach(codes::add);
        return codes;
    }

    /**
     * 获取用户地址列表
     */
    public List<AddressVO> getUserAddresses(Long userId) {
        return addressRepository.findByUserId(userId).stream()
                .map(AddressConverter.INSTANCE::toVO)
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * 添加收货地址
     */
    @Transactional
    public Long addAddress(AddAddressRequest request) {
        CreateAddressCmd cmd = AddressRequestConverter.INSTANCE.toCreateCmd(
                request, UserContextHolder.requireUserId());
        // 如果设置为默认地址，先取消其他默认地址
        if (cmd.isDefault() != null && cmd.isDefault() == 1) {
            addressRepository.cancelAllDefaultByUserId(cmd.userId());
        }

        Address address = Address.create(cmd);
        addressRepository.save(address);
        return address.getId();
    }

    /**
     * 更新收货地址
     */
    @Transactional
    public void updateAddress(UpdateAddressRequest request) {
        Long userId = UserContextHolder.requireUserId();
        Address address = addressRepository.findById(request.getAddressId())
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.ADDRESS_NOT_FOUND));

        if (!address.getUserId().equals(userId)) {
            throw ClientFaultException.of(UserI18nKey.ADDRESS_FORBIDDEN);
        }

        address.updateInfo(AddressRequestConverter.INSTANCE.toUpdateCmd(request));
        addressRepository.update(address);
    }

    /**
     * 删除收货地址
     */
    @Transactional
    public void deleteAddress(Long addressId, Long userId) {
        Address address = addressRepository.findById(addressId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.ADDRESS_NOT_FOUND));
        
        if (!address.getUserId().equals(userId)) {
            throw ClientFaultException.of(UserI18nKey.ADDRESS_FORBIDDEN);
        }

        addressRepository.delete(addressId);
    }

    /**
     * 设置默认地址
     */
    @Transactional
    public void setDefaultAddress(Long addressId, Long userId) {
        Address address = addressRepository.findById(addressId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.ADDRESS_NOT_FOUND));
        
        if (!address.getUserId().equals(userId)) {
            throw ClientFaultException.of(UserI18nKey.ADDRESS_FORBIDDEN);
        }

        // 取消所有默认地址
        addressRepository.cancelAllDefaultByUserId(userId);
        
        // 设置新的默认地址
        address.setAsDefault();
        addressRepository.update(address);
    }

}
