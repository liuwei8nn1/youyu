package com.youyu.auth.interfaces.controller.internal;

import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 角色内部接口（服务间调用专用）
 * <p>
 * 外部不可达：路径在 {@code /internal/auth/**} 下，网关 {@code NotInternal=} 谓词 +
 * {@code InternalPathBlockFilter} 双重兜底。
 * <p>
 * 不加 {@code @Permission}：Feign 调用不带登录上下文，加了必然 403（见《安全规范》）。
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/role")
public class AuthRoleInternalController implements AuthRoleFeignClient {

    @Resource
    private RoleRepository roleRepository;

    @Override
    @GetMapping("/idByCode")
    public Result<Long> getRoleIdByCode(@RequestParam("roleCode") String roleCode) {
        Long roleId = roleRepository.findByRoleCode(roleCode)
                .map(Role::getId)
                .orElse(null);
        if (roleId == null) {
            log.warn("内部查询角色ID未命中，roleCode: {}", roleCode);
        }
        return Result.success(roleId);
    }
}
