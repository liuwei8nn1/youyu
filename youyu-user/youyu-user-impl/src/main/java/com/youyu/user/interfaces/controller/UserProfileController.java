package com.youyu.user.interfaces.controller;

import com.youyu.common.model.Result;
import com.youyu.user.application.service.UserProfileApplicationService;
import com.youyu.user.interfaces.vo.AddressVO;
import com.youyu.user.interfaces.vo.UserProfileVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 用户资料与收货地址（对外）
 * <p>
 * 路径为短路径 {@code /profile}，对外访问入口是 {@code /api/user/profile/**}
 * （网关 {@code user-service} 路由 {@code Path=/api/user/**} + {@code StripPrefix=2}）。
 * <p>
 * 原为 {@code /api/user/profile}，与网关的 StripPrefix 规则冲突：外部请求
 * {@code /api/user/profile/1} 剥掉 {@code api/user} 后下游收到 {@code /profile/1}，
 * 与原类路径 {@code /api/user} 拼不上，实际 404。已统一到短路径约定。
 * <p>
 * 服务间调用请走 {@code /internal/user/**}（见
 * {@code interfaces.controller.internal.UserInternalController}）。
 */
@RestController
@RequestMapping("/profile")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileApplicationService userProfileApplicationService;

    /**
     * 获取用户资料
     */
    @GetMapping("/{userId}")
    public Result<UserProfileVO> getUserProfile(@PathVariable Long userId) {
        Optional<UserProfileVO> profile = userProfileApplicationService.getUserProfile(userId);
        return profile.map(Result::success)
                .orElseGet(() -> Result.error("用户资料不存在"));
    }

    /**
     * 保存或更新用户资料
     */
    @PostMapping
    public Result<Void> saveOrUpdateUserProfile(
            @RequestParam(value = "userId") Long userId,
            @RequestParam(value = "nickname", required = false) String nickname,
            @RequestParam(value = "avatar", required = false) String avatar,
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "phone", required = false) String phone,
            @RequestParam(value = "gender", required = false) Integer gender,
            @RequestParam(value = "birthday", required = false) LocalDateTime birthday,
            @RequestParam(value = "signature", required = false) String signature) {
        
        userProfileApplicationService.saveOrUpdateUserProfile(
                userId, nickname, avatar, email, phone, gender, birthday, signature);
        return Result.success();
    }

    /**
     * 获取用户地址列表
     */
    @GetMapping("/address/{userId}")
    public Result<List<AddressVO>> getUserAddresses(@PathVariable Long userId) {
        List<AddressVO> addresses = userProfileApplicationService.getUserAddresses(userId);
        return Result.success(addresses);
    }

    /**
     * 添加收货地址
     */
    @PostMapping("/address")
    public Result<Long> addAddress(
            @RequestParam(value = "userId") Long userId,
            @RequestParam(value = "receiverName") String receiverName,
            @RequestParam(value = "receiverPhone") String receiverPhone,
            @RequestParam(value = "province") String province,
            @RequestParam(value = "city") String city,
            @RequestParam(value = "district") String district,
            @RequestParam(value = "detailAddress") String detailAddress,
            @RequestParam(value = "zipCode", required = false) String zipCode,
            @RequestParam(value = "isDefault", required = false, defaultValue = "0") Integer isDefault,
            @RequestParam(value = "label", required = false) String label) {
        
        Long addressId = userProfileApplicationService.addAddress(
                userId, receiverName, receiverPhone, province, city, 
                district, detailAddress, zipCode, isDefault, label);
        return Result.success(addressId);
    }

    /**
     * 更新收货地址
     */
    @PutMapping("/address/{addressId}")
    public Result<Void> updateAddress(
            @PathVariable Long addressId,
            @RequestParam(value = "userId") Long userId,
            @RequestParam(value = "receiverName", required = false) String receiverName,
            @RequestParam(value = "receiverPhone", required = false) String receiverPhone,
            @RequestParam(value = "province", required = false) String province,
            @RequestParam(value = "city", required = false) String city,
            @RequestParam(value = "district", required = false) String district,
            @RequestParam(value = "detailAddress", required = false) String detailAddress,
            @RequestParam(value = "label", required = false) String label) {
        
        userProfileApplicationService.updateAddress(
                addressId, userId, receiverName, receiverPhone, 
                province, city, district, detailAddress, label);
        return Result.success();
    }

    /**
     * 删除收货地址
     */
    @DeleteMapping("/address/{addressId}")
    public Result<Void> deleteAddress(
            @PathVariable Long addressId,
            @RequestParam(value = "userId") Long userId) {
        
        userProfileApplicationService.deleteAddress(addressId, userId);
        return Result.success();
    }

    /**
     * 设置默认地址
     */
    @PutMapping("/address/{addressId}/default")
    public Result<Void> setDefaultAddress(
            @PathVariable Long addressId,
            @RequestParam(value = "userId") Long userId) {
        
        userProfileApplicationService.setDefaultAddress(addressId, userId);
        return Result.success();
    }
}
