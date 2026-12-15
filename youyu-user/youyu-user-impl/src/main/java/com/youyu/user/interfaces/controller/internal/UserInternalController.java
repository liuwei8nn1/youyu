package com.youyu.user.interfaces.controller.internal;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.model.Result;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.api.dto.AddressDTO;
import com.youyu.user.api.dto.CreateUserRequest;
import com.youyu.user.api.dto.UserLoginInfo;
import com.youyu.user.api.dto.UserProfileCreateRequest;
import com.youyu.user.api.dto.UserSummaryVO;
import com.youyu.user.application.service.UserCreateApplicationService;
import com.youyu.user.application.service.UserProfileApplicationService;
import com.youyu.user.application.service.UserQueryApplicationService;
import com.youyu.user.application.service.UserSummaryApplicationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import jakarta.annotation.Resource;

/**
 * 用户服务内部接口（服务间调用专用）
 * <p>
 * <b>隔离方式：路径前缀 + 网关三层拦截，不是权限注解</b>
 * <ol>
 *   <li>本类方法在 {@code /internal/user/**} 下，语义上就不属于对外 API</li>
 *   <li>网关每条路由都有 {@code NotInternal=} 谓词，{@code /internal/**} 请求匹配不到任何路由 → 404</li>
 *   <li>{@code InternalRouteGuard} 启动时校验路由，漏写谓词直接阻止启动</li>
 *   <li>{@code InternalPathBlockFilter} 运行时兜底，命中即 403 + ERROR 日志</li>
 * </ol>
 * 注意第 2 条<b>不能靠「internal 路径不写进 Path 谓词」自动成立</b>：
 * {@code Path=/api/user/**} + {@code StripPrefix=2} 会把 {@code /api/user/internal/xxx}
 * 还原成 {@code /internal/xxx}，所以谓词必须显式声明，守卫才会校验。
 * <p>
 * <b>为什么不能加 {@code @Permission}</b>：Feign 调用不带 {@code YY-User-Id}，
 * 下游 {@code GlobalLogFilter} 解析出的 {@code UserInfo} 是 {@code EMPTY}，
 * {@code PermissionLevel#isAllowed} 对未登录上下文 fail closed，加了必然 403。
 * <p>
 * <b>红线</b>：
 * <ul>
 *   <li>禁止在本包内出现列表查询（{@code list/page/search}）。无登录上下文时框架层
 *       租户插件会直接抛异常（fail closed），这类查询不该走到这里</li>
 *   <li>禁止在网关路由里给 {@code /internal/**} 加 Path 谓词</li>
 *   <li>需要外部调用的能力，走对外 Controller 并加 {@code @Permission}</li>
 * </ul>
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RestController
@RequestMapping("/internal/user")
public class UserInternalController implements UserFeignClient {

    @Resource
    private UserQueryApplicationService userQueryApplicationService;
    @Resource
    private UserProfileApplicationService userProfileApplicationService;
    @Resource
    private UserCreateApplicationService userCreateApplicationService;
    @Resource
    private UserSummaryApplicationService userSummaryApplicationService;
    /**
     * 根据用户名查询用户登录信息（供 auth-service 登录时调用）
     */
    @GetMapping("/by-username")
    public Result<UserLoginInfo> getByUsername(@RequestParam(name = "username") String username,
                                               @RequestParam(name = "userType") Integer userType) {
        log.debug("内部查询用户，username: {}, userType: {}", username, userType);
        UserLoginInfo loginInfo = userQueryApplicationService.findByUsername(username, userType);
        return loginInfo != null ? Result.success(loginInfo) : userNotFound();
    }

    /**
     * 根据手机号查询用户登录信息（供 auth-service 登录时调用）
     */
    @GetMapping("byPhone")
    public Result<UserLoginInfo> getByPhone(@RequestParam("phone") String phone,
                                            @RequestParam Integer userType) {
        log.debug("内部查询用户，phone: {}, userType: {}", phone, userType);
        UserLoginInfo loginInfo = userQueryApplicationService.findByPhone(phone, userType);
        return loginInfo != null ? Result.success(loginInfo) : userNotFound();
    }

    /**
     * 根据邮箱查询用户登录信息（供 auth-service 登录时调用）
     */
    @GetMapping("byEmail")
    public Result<UserLoginInfo> getByEmail(@RequestParam("email") String email,
                                            @RequestParam Integer userType) {
        log.debug("内部查询用户，email: {}, userType: {}", email, userType);
        UserLoginInfo loginInfo = userQueryApplicationService.findByEmail(email, userType);
        return loginInfo != null ? Result.success(loginInfo) : userNotFound();
    }

    private static Result<UserLoginInfo> userNotFound() {
        throw BusinessFaultException.of(GenericErrorCode.RESOURCE_NOT_FOUND);
    }

    /**
     * 查询用户的默认收货地址（供 order-service 创建订单时调用）
     */
    @GetMapping("defaultAddress")
    public Result<AddressDTO> getDefaultAddress(@RequestParam("userId") Long userId) {
        return userQueryApplicationService.findDefaultAddress(userId)
                .map(Result::success)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.ADDRESS_NOT_FOUND));
    }

    /** 查询用户选定的地址，归属不匹配与不存在使用相同结果。 */
    @GetMapping("/address")
    public Result<AddressDTO> getAddress(@RequestParam("userId") Long userId,
                                         @RequestParam("addressId") Long addressId) {
        return Result.success(userQueryApplicationService.findAddress(userId, addressId).orElse(null));
    }

    /**
     * 检查用户名是否存在
     */
    @PostMapping("/check-username")
    public Result<Boolean> checkUsername(@RequestParam(value = "username") String username,
                                         @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        return Result.success(userProfileApplicationService.existsByUsername(username, userType));
    }

    /**
     * 检查手机号是否存在
     */
    @PostMapping("/check-phone")
    public Result<Boolean> checkPhone(@RequestParam(value = "phone") String phone,
                                      @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        return Result.success(userProfileApplicationService.existsByPhone(phone, userType));
    }

    /**
     * 检查邮箱是否存在
     */
    @PostMapping("/check-email")
    public Result<Boolean> checkEmail(@RequestParam(value = "email") String email,
                                      @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        return Result.success(userProfileApplicationService.existsByEmail(email, userType));
    }

    /**
     * 创建用户资料（供 auth-service 注册流程调用）
     */
    @PostMapping("/create-profile")
    public Result<Long> createUserProfile(@RequestBody UserProfileCreateRequest request) {
        return Result.success(userProfileApplicationService.registerCustomer(request));
    }

    /**
     * 创建用户（供 auth-service 注册流程调用，一次性完成资料创建 + 默认角色分配）
     * <p>
     * 由原 {@code UserCreateController}（{@code /api/user/create}）迁入。
     * 迁移前 {@code UserFeignClient} 声明的是 {@code /user/create}，与实际端点
     * {@code /api/user/create} 不匹配，注册链路必然 404；迁到统一的 {@code /internal/user}
     * 前缀后与 Feign 声明对齐。
     */
    @PostMapping("/create")
    public Result<Long> createUser(@RequestBody CreateUserRequest request) {
        return Result.success(userCreateApplicationService.createUser(request));
    }

    /**
     * 批量查询用户摘要（列表页回填用户名 / 昵称 / 头像）。
     * <p>
     * 按明确的身份ID集合精确查询，不是可枚举的列表接口；只返回最小字段。
     * {@code yy_user_profile} 不是商户作用域表，不存在按商户越界的问题。
     */
    @PostMapping("/summaries")
    public Result<List<UserSummaryVO>> findSummaries(@RequestBody List<Long> ids) {
        return Result.success(userSummaryApplicationService.findSummaries(ids));
    }
}
