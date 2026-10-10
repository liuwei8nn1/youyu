package com.youyu.user.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.application.dto.AddAddressRequest;
import com.youyu.user.application.dto.SaveUserProfileRequest;
import com.youyu.user.application.dto.UpdateAddressRequest;
import com.youyu.user.application.service.UserProfileApplicationService;
import com.youyu.user.interfaces.vo.AddressVO;
import com.youyu.user.interfaces.vo.UserProfileVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

/**
 * 用户资料与收货地址（对外）
 * <p>
 * 短路径 {@code /profile}，对外入口 {@code /api/user/profile/**}
 * （网关 {@code user-service} 路由 {@code Path=/api/user/**} + {@code StripPrefix=2}）。
 * <p>
 * 服务间调用走 {@code /internal/user/**}（见 {@code UserInternalController}）。
 * <p>
 * <b>身份一律取自登录上下文，不接受 userId 入参。</b>
 * {@code @Permission} 只管身份级准入，「这条记录归不归我」是数据级判断，两者都要有。
 * 客服查他人资料请另开 {@code STAFF} 端点。
 * <p>
 * 主键区别：资料按身份ID（{@link UserContextHolder#requireSid()}）存，
 * 收货地址按 userId（{@link UserContextHolder#requireUserId()}）存。
 */
@RestController
@RequestMapping("/profile")
@Permission(Permission.LOGIN)
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileApplicationService userProfileApplicationService;

    /**
     * 获取当前登录用户的资料
     */
    @GetMapping
    public Result<UserProfileVO> getUserProfile() {
        Optional<UserProfileVO> profile = userProfileApplicationService.getUserProfile(UserContextHolder.requireSid());
        return profile.map(Result::success)
                .orElseGet(() -> Result.error("用户资料不存在"));
    }

    /**
     * 保存或更新当前登录用户的资料
     */
    @PostMapping
    public Result<Void> saveOrUpdateUserProfile(@Valid @RequestBody SaveUserProfileRequest request) {
        userProfileApplicationService.saveOrUpdateUserProfile(
                UserContextHolder.requireSid(), request.getNickname(), request.getAvatar(),
                request.getEmail(), request.getPhone(), request.getGender(),
                null, request.getSignature());
        return Result.success();
    }

    /**
     * 获取当前登录用户的地址列表
     */
    @GetMapping("/address")
    public Result<List<AddressVO>> getUserAddresses() {
        List<AddressVO> addresses = userProfileApplicationService.getUserAddresses(UserContextHolder.requireUserId());
        return Result.success(addresses);
    }

    /**
     * 添加当前登录用户的收货地址
     */
    @PostMapping("/address")
    public Result<String> addAddress(@Valid @RequestBody AddAddressRequest request) {
        Long addressId = userProfileApplicationService.addAddress(
                UserContextHolder.requireUserId(), request.getReceiverName(), request.getReceiverPhone(),
                request.getProvince(), request.getCity(), request.getDistrict(),
                request.getDetailAddress(), request.getZipCode(), request.getIsDefault(), request.getLabel());
        return Result.success(String.valueOf(addressId));
    }

    /**
     * 更新当前登录用户的收货地址
     */
    @PutMapping("/address/{addressId}")
    public Result<Void> updateAddress(
            @PathVariable Long addressId,
            @Valid @RequestBody UpdateAddressRequest request) {
        userProfileApplicationService.updateAddress(
                addressId, UserContextHolder.requireUserId(), request.getReceiverName(),
                request.getReceiverPhone(), request.getProvince(), request.getCity(),
                request.getDistrict(), request.getDetailAddress(), request.getLabel());
        return Result.success();
    }

    /**
     * 删除当前登录用户的收货地址
     */
    @DeleteMapping("/address/{addressId}")
    public Result<Void> deleteAddress(@PathVariable Long addressId) {
        userProfileApplicationService.deleteAddress(addressId, UserContextHolder.requireUserId());
        return Result.success();
    }

    /**
     * 设置当前登录用户的默认地址
     */
    @PutMapping("/address/{addressId}/default")
    public Result<Void> setDefaultAddress(@PathVariable Long addressId) {
        userProfileApplicationService.setDefaultAddress(addressId, UserContextHolder.requireUserId());
        return Result.success();
    }
}