package com.youyu.auth.interfaces.controller.internal;

import com.youyu.auth.api.client.UserIdentityFeignClient;
import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.auth.application.service.UserIdentityApplicationService;
import com.youyu.common.model.Result;
import com.youyu.common.validator.PasswordPolicy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户身份内部接口（服务间调用专用）
 * <p>
 * 由原 {@code /user} 接口迁入。迁移原因有二：
 * <ol>
 *   <li><b>路径不对齐</b>：{@code UserIdentityCreateApi} 声明的是
 *       {@code /user/createUserIdentity}，而原 Controller 端点是
 *       {@code /user/createIdentity}（少一个 {@code User}），调用必然 404。
 *       因为该 Feign 方法零调用方，问题一直没暴露。</li>
 *   <li><b>原路径会对外暴露</b>：网关 {@code auth-protected} 路由是
 *       {@code Path=/api/auth/**} + {@code StripPrefix=2}，外部请求
 *       {@code /api/auth/user/createIdentity} 剥掉 {@code /api/auth} 后正好命中
 *       {@code /user/createIdentity}，等于把「供内部服务调用」的接口开放给了公网。</li>
 * </ol>
 * <p>
 * 迁到 {@code /internal/auth/**} 后，外部请求无法命中任何路由（404），
 * 且 {@code InternalPathBlockFilter} 会兜底 403。
 * <p>
 * <b>同批迁走的 {@code /user/changePassword} 已迁回对外</b>，见
 * {@link com.youyu.auth.interfaces.controller.UserIdentityController}：
 * 「改自己的密码」是终端用户自助操作，不是服务间编排动作，塞进 internal
 * 会让它变成任何 Feign 都调不到的死端点。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/user")
public class AuthIdentityInternalController implements UserIdentityFeignClient {

    @Resource
    private UserIdentityApplicationService userIdentityApplicationService;

    /**
     * 创建用户身份（供内部服务调用）
     */
    @PostMapping("/createIdentity")
    @Override
    public Result<CreateUserIdentityResponse> createUserIdentity(@RequestBody CreateUserIdentityRequest request) {
        log.info("内部服务创建用户身份，username: {}, userType: {}", request.getUsername(), request.getUserType());

        // 1. 参数校验
        if (request.getUsername() == null || request.getUsername().trim().isEmpty()) {
            return Result.error("用户名不能为空");
        }
        try {
            PasswordPolicy.validate(request.getPassword());
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        }

        return Result.success(userIdentityApplicationService.createUserIdentity(request));
    }
}