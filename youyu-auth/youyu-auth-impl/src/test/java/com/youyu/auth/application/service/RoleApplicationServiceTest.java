package com.youyu.auth.application.service;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;

import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.framework.context.UserContextHolder;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

/**
 * RoleApplicationService#getAssignableRoles 的过滤边界测试
 * <p>
 * 回归点：canAssign 曾只 catch IllegalArgumentException，而 assertAssignable 抛的是
 * ClientFaultException / BusinessFaultException（都继承 YouyuException），导致一个不可分配角色
 * 就让整个「可分配角色」列表接口抛异常。
 */
public class RoleApplicationServiceTest {

    @After
    public void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    public void getAssignableRolesShouldFilterInsteadOfThrowing() throws Exception {
        Role ownerRole = role("MERCHANT_OWNER", 1);
        Role staffRole = role("MERCHANT_STAFF", 1);
        Role disabledRole = role("DISABLED_ROLE", 0);
        RoleApplicationService service = newService(List.of(ownerRole, disabledRole, staffRole));

        // 未登录但带商户上下文：跳过调用者权限子集计算，只验证归属/内置角色过滤
        UserContextHolder.setUserInfo(UserInfo.builder().merchantId(10L).build());

        List<RoleVO> result = service.getAssignableRoles();

        Assert.assertEquals(1, result.size());
        Assert.assertEquals("MERCHANT_STAFF", result.get(0).getRoleCode());
    }

    @Test
    public void assignOtherMerchantRoleShouldBePermissionDenied403() throws Exception {
        RoleApplicationService service = newService(List.of(role("OTHER_MERCHANT_ADMIN", 1)));

        try {
            service.assertAssignable(role("OTHER_MERCHANT_ADMIN", 1), 20L);
            Assert.fail("expected PermissionException");
        } catch (PermissionException e) {
            Assert.assertEquals("403002", e.code());
            Assert.assertEquals(403, e.httpStatus());
        }
    }

    private static Role role(String code, int status) {
        return new Role()
                .setRoleCode(code)
                .setRoleName(code)
                .setUserType(UserType.STAFF.getValue())
                .setMerchantId(10L)
                .setStatus(status);
    }

    private static RoleApplicationService newService(List<Role> roles) throws Exception {
        RoleRepository repository = (RoleRepository) Proxy.newProxyInstance(
                RoleRepository.class.getClassLoader(),
                new Class<?>[]{RoleRepository.class},
                (proxy, method, args) -> {
                    if ("listAll".equals(method.getName())) {
                        return roles;
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType == Optional.class) {
                        return Optional.empty();
                    }
                    if (returnType == List.class) {
                        return List.of();
                    }
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class) {
                        return 0;
                    }
                    return null;
                });
        RoleApplicationService service = new RoleApplicationService();
        Field field = RoleApplicationService.class.getDeclaredField("roleRepository");
        field.setAccessible(true);
        field.set(service, repository);
        return service;
    }
}