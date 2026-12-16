package com.youyu.auth.infrastructure.external.adapter;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.UserLoginInfo;
import com.youyu.user.api.dto.CreateUserRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class UserServiceAdapterTest {

    @Before
    public void initI18n() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("base", "messages");
        source.setDefaultEncoding("UTF-8");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @After
    public void clearI18n() {
        I18N.messageSource = null;
        I18N.localeSupplier = LocaleContextHolder::getLocale;
        LocaleContextHolder.resetLocaleContext();
    }

    private static UserServiceAdapter adapterReturning(Result<UserLoginInfo> result) {
        UserFeignClient client = (UserFeignClient) Proxy.newProxyInstance(
                UserFeignClient.class.getClassLoader(),
                new Class<?>[]{UserFeignClient.class},
                (proxy, method, args) -> {
                    if ("getByUsername".equals(method.getName())) {
                        return result;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        UserServiceAdapter adapter = new UserServiceAdapter();
        try {
            Field field = UserServiceAdapter.class.getDeclaredField("userFeignClient");
            field.setAccessible(true);
            field.set(adapter, client);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return adapter;
    }

    private static UserServiceAdapter adapterReturningCreatedUser(Result<Long> result) {
        UserFeignClient client = (UserFeignClient) Proxy.newProxyInstance(
                UserFeignClient.class.getClassLoader(), new Class<?>[]{UserFeignClient.class},
                (proxy, method, args) -> "createUser".equals(method.getName())
                        ? result : throwUnsupported(method.getName()));
        UserServiceAdapter adapter = new UserServiceAdapter();
        try {
            Field field = UserServiceAdapter.class.getDeclaredField("userFeignClient");
            field.setAccessible(true);
            field.set(adapter, client);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return adapter;
    }

    private static Object throwUnsupported(String methodName) {
        throw new UnsupportedOperationException(methodName);
    }

    @Test
    public void foundUserIsPresent() {
        UserLoginInfo info = UserLoginInfo.builder().identityId(1L).build();
        Optional<UserLoginInfo> result = adapterReturning(Result.success(info))
                .findByUsername("alice", 1);
        assertTrue(result.isPresent());
        assertSame(info, result.get());
    }

    @Test
    public void resourceNotFoundIsTreatedAsMissingUser() {
        Optional<UserLoginInfo> result = adapterReturning(
                Result.error(GenericErrorCode.RESOURCE_NOT_FOUND.code(), "资源不存在"))
                .findByUsername("nobody", 1);
        assertFalse(result.isPresent());
    }

    @Test
    public void otherBusinessFailureIsPassedThrough() {
        try {
            adapterReturning(Result.error("409003", "状态不允许"))
                    .findByUsername("alice", 1);
            fail("应抛出 RemoteFaultException");
        } catch (RemoteFaultException e) {
            assertEquals("409003", e.code());
            assertEquals(200, e.httpStatus());
        }
    }

    @Test
    public void nullResultIsServerFault() {
        try {
            adapterReturning(null).findByUsername("alice", 1);
            fail("应抛出 RemoteFaultException");
        } catch (RemoteFaultException e) {
            assertEquals(500, e.httpStatus());
        }
    }

    @Test
    public void createUserSuccessReturnsId() {
        assertEquals(Long.valueOf(7L), adapterReturningCreatedUser(Result.success(7L))
                .createUser(new CreateUserRequest().of(1L, "alice", null, null, null, 1, null, false)));
    }

    @Test
    public void createUserSuccessWithoutIdIsServerFault() {
        try {
            adapterReturningCreatedUser(Result.success((Long) null))
                    .createUser(new CreateUserRequest().of(1L, "alice", null, null, null, 1, null, false));
            fail("成功但缺少 userId 应抛服务端故障");
        } catch (RemoteFaultException e) {
            assertEquals(500, e.httpStatus());
        }
    }

    @Test
    public void createUserBusinessFailureIsPassedThrough() {
        try {
            adapterReturningCreatedUser(Result.error("409003", "状态不允许"))
                    .createUser(new CreateUserRequest().of(1L, "alice", null, null, null, 1, null, false));
            fail("业务失败应透传");
        } catch (RemoteFaultException e) {
            assertEquals("409003", e.code());
            assertEquals(200, e.httpStatus());
        }
    }
}
