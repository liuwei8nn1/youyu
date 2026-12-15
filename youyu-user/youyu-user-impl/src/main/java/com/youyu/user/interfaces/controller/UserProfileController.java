package com.youyu.user.interfaces.controller;

import com.youyu.common.exception.GenericErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.application.dto.AddAddressRequest;
import com.youyu.user.application.dto.SaveUserProfileRequest;
import com.youyu.user.application.dto.UpdateAddressRequest;
import com.youyu.user.application.service.UserProfileApplicationService;
import com.youyu.user.interfaces.vo.AddressVO;
import com.youyu.user.interfaces.vo.UserProfileVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import jakarta.annotation.Resource;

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
@Tag(name = "用户资料与收货地址", description = "用户资料与收货地址（对外）")
@RestController
@RequestMapping("/profile")
@Permission(Permission.LOGIN)
public class UserProfileController {

    @Resource
    private UserProfileApplicationService userProfileApplicationService;
    /**
     * 获取当前登录用户的资料
     */
    @Operation(summary = "获取当前登录用户的资料")
    @GetMapping
    public Result<UserProfileVO> getUserProfile() {
        UserProfileVO profile = userProfileApplicationService.getUserProfile(UserContextHolder.requireSid());
        AssertBusiness.assertNotNullWithCode(profile, GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.USER_PROFILE_NOT_FOUND);
        return Result.success(profile);
    }

    /**
     * 保存或更新当前登录用户的资料
     */
    @Operation(summary = "保存或更新当前登录用户的资料")
    @PostMapping
    public Result<Void> saveOrUpdateUserProfile(@Valid @RequestBody SaveUserProfileRequest request) {
        userProfileApplicationService.saveOrUpdateUserProfile(request);
        return Result.success();
    }

    /**
     * 获取当前登录用户的地址列表
     */
    @Operation(summary = "获取当前登录用户的地址列表")
    @GetMapping("/address")
    public Result<List<AddressVO>> getUserAddresses() {
        List<AddressVO> addresses = userProfileApplicationService.getUserAddresses(UserContextHolder.requireUserId());
        return Result.success(addresses);
    }

    /**
     * 添加当前登录用户的收货地址
     */
    @Operation(summary = "添加当前登录用户的收货地址")
    @PostMapping("/address")
    public Result<String> addAddress(@Valid @RequestBody AddAddressRequest request) {
        Long addressId = userProfileApplicationService.addAddress(request);
        return Result.success(String.valueOf(addressId));
    }

    /**
     * 更新当前登录用户的收货地址
     */
    @Operation(summary = "更新当前登录用户的收货地址")
    @PostMapping("updateAddress")
    public Result<Void> updateAddress(@Valid @RequestBody UpdateAddressRequest request) {
        userProfileApplicationService.updateAddress(request);
        return Result.success();
    }

    /**
     * 删除当前登录用户的收货地址
     */
    @Operation(summary = "删除当前登录用户的收货地址")
    @PostMapping("deleteAddress")
    public Result<Void> deleteAddress(@RequestParam("addressId") Long addressId) {
        userProfileApplicationService.deleteAddress(addressId, UserContextHolder.requireUserId());
        return Result.success();
    }

    /**
     * 设置当前登录用户的默认地址
     */
    @Operation(summary = "设置当前登录用户的默认地址")
    @PostMapping("setDefaultAddress")
    public Result<Void> setDefaultAddress(@RequestParam("addressId") Long addressId) {
        userProfileApplicationService.setDefaultAddress(addressId, UserContextHolder.requireUserId());
        return Result.success();
    }
}