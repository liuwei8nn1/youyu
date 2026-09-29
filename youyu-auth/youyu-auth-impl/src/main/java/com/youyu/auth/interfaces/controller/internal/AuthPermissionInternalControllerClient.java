package com.youyu.auth.interfaces.controller.internal;

import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.application.service.RolePermissionApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限码查询内部接口（服务间专用）
 * <p>
 * <b>为什么不放在对外 Controller 里</b>：本端点是 {@code AuthServiceClient} 的
 * 权限判定回源目标，每个带 {@code @Permission("业务码")} 的业务接口在鉴权时都会
 * 调它。如果它同时暴露给外部，会产生两个问题：
 * <ol>
 *   <li><b>越权枚举</b>：调用方能传任意 {@code userId}，拉出别人的完整权限码清单，
 *       用于反推平台的角色配置</li>
 *   <li><b>无限递归</b>：一旦本端点自己也带 {@code @Permission("业务码")}，
 *       链路会变成「切面 → SDK → Feign 回源 → 切面 → …」直到 StackOverflowError。
 *       放在 internal 并保持零 {@code @Permission}，就切断了这个环</li>
 * </ol>
 * <p>
 * <b>隔离方式</b>：路径以 {@code /internal/auth/} 开头，外部请求会被网关的
 * {@code NotInternal} 谓词与 {@code InternalPathBlockFilter} 拦掉。
 * internal 接口<b>不</b>加 {@code @Permission} —— Feign 调用不带登录态，
 * 加了会被切面判为未登录（401），导致其他服务调不通。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/permission")
public class AuthPermissionInternalControllerClient implements AuthFeignClient {

    @Resource
    private RolePermissionApplicationService rolePermissionService;

    /**
     * 获取指定用户的权限码列表（{@code AuthServiceClient} 的回源目标）
     * <p>
     * 权限维度是 {@code (userId, userType)}：{@code yy_user_identity} 上有
     * {@code uk_user_id_user_type_delete_time} 唯一键，一个 (userId, userType)
     * 唯一对应一个身份，所以按这两个字段查不会串号。
     *
     * @param userId   用户ID
     * @param userType 用户类型
     * @return 权限码列表；无角色或无授权时返回空列表（fail closed，由调用方拒绝）
     */
    @GetMapping("/getUserPermissions")
    @Override
    public Result<List<String>> getUserPermissions(@RequestParam("userId") Long userId,
                                                   @RequestParam("userType") Integer userType) {
        return Result.success(rolePermissionService.getUserPermissions(userId, userType));
    }
}