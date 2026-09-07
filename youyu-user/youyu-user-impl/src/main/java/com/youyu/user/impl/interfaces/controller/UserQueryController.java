package com.youyu.user.impl.interfaces.controller;

import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.interceptor.ExportContextHolder;
import com.youyu.user.api.dto.*;
import com.youyu.user.impl.application.service.UserProfileApplicationService;
import com.youyu.user.impl.application.service.UserQueryApplicationService;
import com.youyu.user.impl.domain.dto.UserQueryDTO;
import com.youyu.user.impl.domain.model.UserProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 用户查询控制器
 * 供 auth-service 调用，用于登录时查询用户信息
 */
@Slf4j
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserQueryController {

    private final UserQueryApplicationService userQueryApplicationService;
    private final UserProfileApplicationService userProfileApplicationService;

    /**
     * 根据用户名查询用户登录信息
     * 供 auth-service 调用
     */
    @GetMapping("/by-username")
    public Result<UserLoginInfo> getByUsername(@RequestParam(name = "username") String username,
                                               @RequestParam(name = "userType")  Integer userType) {
        log.debug("查询用户，username: {}, userType: {}", username, userType);
        return userQueryApplicationService.findByUsername(username)
                .map(Result::success)
                .orElseGet(() -> Result.error("用户不存在"));
    }

    /**
     * 用户列表查询
     * <a href="http://localhost:9005/user/list?export=1&async=1">export async</a>
     * <a href="http://localhost:9005/user/list?export=1">export sync</a>
     * <p>
     * 支持导出：前端携带 {@code export=1} 时，走导出链路（同步流式 / 异步提交任务）。
     * 导出请求下业务只登记数据源 {@link com.youyu.framework.export.provider.ExportDataProvider}，
     * 由框架代管 count 上限检查 + 分批取数，不再全量查询占内存。
     */
    @GetMapping("/list")
    // @Permission(Permission.LOGIN)
    @Export(i18nPrefix = "export.userProfile.", filename = "用户资料", type = "user",
            value = "username,nickname,phone,email,gender,birthday",
            format = ExportFormat.CSV)
    public Result<Page<UserProfile>> list(ProxyRequest q, UserQueryDTO userQueryDTO) {
        // 导出请求：登记数据源，框架 count 上限检查 + 分批取数（此处不真正查询）
        if (ExportContextHolder.isExportRequest(q.getRequest())) {
            ExportContextHolder.setProvider(q.getRequest(),
                    userQueryApplicationService.newExportProvider(userQueryDTO));
            return Result.success();
        }
        // 普通请求：原样分页
        return Result.success(userQueryApplicationService.list(q.getPage(), userQueryDTO));
    }

    /**
     * 根据手机号查询用户登录信息
     * 供 auth-service 调用
     */
    @GetMapping("/by-phone/{phone}")
    public Result<UserLoginInfo> getByPhone(@PathVariable String phone,
                                            @RequestParam Integer userType) {
        log.debug("查询用户，phone: {}, userType: {}", phone, userType);
        return userQueryApplicationService.findByPhone(phone)
                .map(Result::success)
                .orElseGet(() -> Result.error("用户不存在"));
    }

    /**
     * 根据邮箱查询用户登录信息
     * 供 auth-service 调用
     */
    @GetMapping("/by-email/{email}")
    public Result<UserLoginInfo> getByEmail(@PathVariable String email,
                                            @RequestParam Integer userType) {
        log.debug("查询用户，email: {}, userType: {}", email, userType);
        return userQueryApplicationService.findByEmail(email)
                .map(Result::success)
                .orElseGet(() -> Result.error("用户不存在"));
    }

    /**
     * 查询用户的默认收货地址
     * 供 order-service 调用
     *
     * @param userId 用户ID
     * @return 默认收货地址
     */
    @GetMapping("/default-address/{userId}")
    public Result<AddressDTO> getDefaultAddress(@PathVariable Long userId) {
        return userQueryApplicationService.findDefaultAddress(userId)
                .map(Result::success)
                .orElseGet(() -> Result.error("未找到默认收货地址"));
    }

    // ==================== 注册相关接口 ====================

    /**
     * 检查用户名是否存在
     */
    @PostMapping("/check-username")
    public Result<Boolean> checkUsername(@RequestParam(value = "username") String username,
                                         @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        boolean exists = userProfileApplicationService.existsByUsername(username, userType);
        return Result.success(exists);
    }

    /**
     * 检查手机号是否存在
     */
    @PostMapping("/check-phone")
    public Result<Boolean> checkPhone(@RequestParam(value = "phone") String phone,
                                      @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        boolean exists = userProfileApplicationService.existsByPhone(phone, userType);
        return Result.success(exists);
    }

    /**
     * 检查邮箱是否存在
     */
    @PostMapping("/check-email")
    public Result<Boolean> checkEmail(@RequestParam(value = "email") String email,
                                      @RequestParam(value = "userType", required = false, defaultValue = "1") Integer userType) {
        boolean exists = userProfileApplicationService.existsByEmail(email, userType);
        return Result.success(exists);
    }

    /**
     * 创建用户资料（供auth服务调用）
     */
    @PostMapping("/create-profile")
    public Result<Long> createUserProfile(@RequestBody UserProfileCreateRequest request) {
        Long userId = userProfileApplicationService.registerCustomer(request);
        return Result.success(userId);
    }
}
