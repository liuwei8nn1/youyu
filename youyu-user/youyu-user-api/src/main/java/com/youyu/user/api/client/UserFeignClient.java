package com.youyu.user.api.client;

import com.youyu.common.model.Result;
import com.youyu.user.api.dto.AddressDTO;
import com.youyu.user.api.dto.CreateUserRequest;
import com.youyu.user.api.dto.UserLoginInfo;
import com.youyu.user.api.dto.UserProfileCreateRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

/**
 * 用户服务 Feign 客户端（服务间调用）
 * <p>
 * 对应 user-service 的内部接口 {@code /internal/user/**}（见
 * {@code com.youyu.user.interfaces.controller.internal.UserInternalController}）。
 * <p>
 * <b>为什么不加 {@code @Permission}</b>：Feign 调用不带 {@code YY-User-Id}，下游
 * {@code GlobalLogFilter} 解析出的 {@code UserInfo} 为 {@code EMPTY}，
 * {@code PermissionLevel#isAllowed} 对未登录上下文 fail closed，加了必然 403。
 * 隔离靠「网关不路由 {@code /internal/**}」——配置层默认拒绝，不依赖运行时代码。
 * <p>
 * <b>红线</b>：{@code /internal/**} 下禁止出现列表查询。无登录上下文时
 * {@code MerchantScopedRepositoryImpl} 不追加 {@code merchant_id} 条件，列表会跨商户泄漏。
 * <p>
 * 工作模式:
 * - 如果配置了 service.url.user-service: 直接使用该 URL(K8s 环境,负载均衡由 K8s 处理)
 * - 如果未配置 service.url.user-service: 使用 name 从注册中心查找(传统微服务架构,客户端负载均衡)
 * <p>
 * <b>name 修正</b>：{@code youyu-user} → {@code user-service}。原值不是 Nacos 实际注册名
 * （见 {@code youyu-user-bootstrap} 的 {@code spring.application.name}），
 * dev 环境靠 {@code url} 直连侥幸能通，<b>生产走服务发现必然找不到服务</b>。
 */
@FeignClient(name = "user-service", path = "/internal/user", url = "${service.url.user-service:}")
public interface UserFeignClient {

    /**
     * 根据用户名查询用户登录信息
     * @param username 用户名
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    @GetMapping("/by-username")
    Result<UserLoginInfo> getByUsername(@RequestParam(name = "username") String username,
                                        @RequestParam(name = "userType")  Integer userType);

    /**
     * 根据手机号查询用户登录信息
     * @param phone 手机号
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    @GetMapping("/by-phone/{phone}")
    Result<UserLoginInfo> getByPhone(@PathVariable("phone") String phone,
                                     @RequestParam("userType") Integer userType);

    /**
     * 根据邮箱查询用户登录信息
     * @param email 邮箱
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    @GetMapping("/by-email/{email}")
    Result<UserLoginInfo> getByEmail(@PathVariable("email") String email,
                                     @RequestParam("userType") Integer userType);

    /**
     * 查询用户的默认收货地址
     *
     * @param userId 用户ID
     * @return 默认收货地址
     */
    @GetMapping("/default-address/{userId}")
    Result<AddressDTO> getDefaultAddress(@PathVariable("userId") Long userId);

    /**
     * 检查用户名是否存在
     */
    @PostMapping("/check-username")
    Result<Boolean> checkUsername(@RequestParam("username") String username,
                                  @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType);

    /**
     * 检查手机号是否存在
     */
    @PostMapping("/check-phone")
    Result<Boolean> checkPhone(@RequestParam("phone") String phone,
                               @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType);

    /**
     * 检查邮箱是否存在
     */
    @PostMapping("/check-email")
    Result<Boolean> checkEmail(@RequestParam("email") String email,
                               @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType);

    /**
     * 创建用户资料（供auth服务调用）
     */
    @PostMapping("/create-profile")
    Result<Long> createUserProfile(@RequestBody UserProfileCreateRequest request);

    /**
     * 创建用户（供auth服务调用）
     * <p>
     * 对应 {@code UserInternalController#createUser}（{@code /internal/user/create}）。
     */
    @PostMapping("/create")
    Result<Long> createUser(@RequestBody CreateUserRequest request);
}
