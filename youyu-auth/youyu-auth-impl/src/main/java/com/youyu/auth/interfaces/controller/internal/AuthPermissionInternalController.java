package com.youyu.auth.interfaces.controller.internal;

import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.application.service.MenuApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限码查询内部接口（服务间专用）
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/permission")
public class AuthPermissionInternalController implements AuthFeignClient {

    @Resource
    private MenuApplicationService menuApplicationService;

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
        return Result.success(menuApplicationService.getUserPermissions(userId, userType));
    }
}