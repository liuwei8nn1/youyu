package com.youyu.auth.sdk.aspect;

import java.lang.reflect.Method;
import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.sdk.AuthServiceClient;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.model.Result;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.UserContextUtils;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link PermissionCheckAspect} 类级 / 方法级权限注解解析测试
 * <p>
 * 守住的核心约定：<b>方法级完全覆盖类级，不合并</b>。
 * 这条规则是「给整类兜一个基础权限，再逐个方法细化或放行」这种写法能成立的前提。
 * 哪天若被改成「取交集」或「类级覆盖方法级」，本测试会立刻红掉 ——
 * 那属于权限语义变更，不该被无声改掉。
 * <p>
 * 纯 POJO 测试：切面是普通类，直接 new；登录身份通过
 * {@code RequestContextHolder} + 桩 request 注入（{@code RequestContextUtil} 从那里取值），
 * 不需要 Spring 容器 / 数据库 / Nacos。
 */
class PermissionCheckAspectTest {

    /** 当前测试身份被授予的业务权限码，由各用例按需改写 */
    private List<String> granted = List.of("role:view");

    private PermissionCheckAspect aspect;

    // ==================== 测试用 Controller 桩 ====================

    /** 类级兜底：整类都要 {@code role:view} */
    @Permission("role:view")
    static class ClassLevelController {
        /** 无方法级注解 → 沿用类级的 {@code role:view} */
        public void inheritedFromClass() {
        }

        /** 方法级细化：要求 {@code user:delete} */
        @Permission("user:delete")
        public void refinedByMethod() {
        }

        /** 方法级放宽：登录即可，不要求 {@code role:view} */
        @Permission(Permission.LOGIN)
        public void openedByMethod() {
        }

        /** 方法级显式关闭：无需任何权限 */
        @Permission(Permission.NONE)
        public void openedExplicitly() {
        }

        /**
         * 退化写法：裸 {@code @Permission}（value 为空）
         * <p>
         * 方法级覆盖类级，所以它不但没保护，还把类级的 {@code role:view} 一起吞掉了。
         */
        @Permission
        public void degradedByEmptyValue() {
        }
    }

    /** 没有类级注解，只有方法级 —— 不应被类级逻辑误伤 */
    static class MethodOnlyController {
        @Permission("role:view")
        public void onlyMethodHasAnnotation() {
        }
    }

    /** 方法级注解标在基类上，验证沿继承链查找 */
    static class BaseController {
        @Permission("role:view")
        public void declaredOnBaseClass() {
        }

        /** 基类里没有任何注解 */
        public void plainOnBaseClass() {
        }
    }

    /** 类级注解标在子类上 */
    @Permission("menu:view")
    static class SubController extends BaseController {
        /** 自身无方法级注解 → 应回落到类级的 {@code menu:view} */
        public void inheritsClassLevel() {
        }
    }

    /**
     * 父类方法带 {@code @Permission}，子类 {@code @Override} 后<b>没有</b>重复声明
     * <p>
     * 这是最容易把权限要求悄悄弄丢的写法：{@link Method#getAnnotation} 只看方法自身
     * 声明的那份，子类 override 出来的方法对象上并没有父类那份注解。
     */
    static class OverrideBase {
        @Permission("role:delete")
        public void overridable() {
        }
    }

    static class OverrideSub extends OverrideBase {
        @Override
        public void overridable() {
        }
    }

    // ==================== 用例 ====================

    @BeforeEach
    void setUp() {
        // I18N.msg 在 messageSource 为 null 时直接抛 IllegalStateException；
        // 给个空的 StaticMessageSource，让断言聚焦在「抛哪种认证/权限异常」。
        // 查不到文案时 I18N.msg 内部会兜底返回 code，不会影响这里的判断。
        I18N.messageSource = new StaticMessageSource();

        granted = List.of("role:view");
        // 桩在<b>调用时</b>才读 granted，所以各用例可以自由改写授权清单
        AuthFeignClient stub = (userId, userType) -> Result.success(granted);
        aspect = new PermissionCheckAspect(new AuthServiceClient(stub));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        I18N.messageSource = null;
    }

    @Test
    @DisplayName("类级注解：方法没写 @Permission 时沿用类级权限码，有该码就放行")
    void classLevelAppliesWhenMethodHasNoAnnotation() {
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertDoesNotThrow(() -> check(ClassLevelController.class, "inheritedFromClass"));
    }

    @Test
    @DisplayName("类级注解不等于全类放行：缺该码就 403")
    void classLevelStillDeniesWhenCodeMissing() {
        granted = List.of("menu:create");
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        // SubController 的类级是 menu:view，当前身份只有 menu:create → 403
        assertThrows(PermissionException.class,
                () -> check(SubController.class, "inheritsClassLevel"));
    }

    @Test
    @DisplayName("方法级完全覆盖类级：方法要的码没授权 → 403，不会被类级兜底放行")
    void methodLevelOverridesClassLevelAndDenies() {
        // 该身份有 role:view（类级要求）但没有 user:delete（方法级要求）→ 必须 403。
        // 若实现错误地「类级通过就放行」，这条会红。
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertThrows(PermissionException.class,
                () -> check(ClassLevelController.class, "refinedByMethod"));
    }

    @Test
    @DisplayName("方法级覆盖类级：方法要的码有授权就放行")
    void methodLevelOverridesClassLevelAndPasses() {
        granted = List.of("role:view", "user:delete");
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertDoesNotThrow(() -> check(ClassLevelController.class, "refinedByMethod"));
    }

    @Test
    @DisplayName("方法级可以把类级要求放宽成「登录即可」")
    void methodLevelCanLoosenClassLevel() {
        // 一个业务码都没有，但 @Permission(LOGIN) 只要求登录 → 放行
        granted = List.of();
        loginAsStaff(2L, 10L);

        assertDoesNotThrow(() -> check(ClassLevelController.class, "openedByMethod"));
    }

    @Test
    @DisplayName("方法级 @Permission(NONE) 完全跳过检查，匿名也放行")
    void noneSkipsCheckEvenWhenAnonymous() {
        loginAsAnonymous();

        assertDoesNotThrow(() -> check(ClassLevelController.class, "openedExplicitly"));
    }

    @Test
    @DisplayName("@Permission 留空 value 退化为「无门槛」：匿名也放行，且会吞掉类级保护")
    void emptyValueOpensEndpointEvenWhenAnonymous() {
        // 类级要 role:view，但方法上写了裸 @Permission —— 方法级完全覆盖类级，
        // 而 value 空时切面在「登录校验」之前就 return，所以匿名调用同样放行。
        // 这是刻意保留的行为（只记 ERROR、不拦截），用测试把语义钉住：
        // 哪天有人把它改成 fail-closed，这里会红，那属于权限语义变更，应当显式讨论。
        loginAsAnonymous();

        assertDoesNotThrow(() -> check(ClassLevelController.class, "degradedByEmptyValue"));
    }

    @Test
    @DisplayName("匿名访问需要权限的端点 → AuthFailException（未登录，HTTP 401）")
    void anonymousDenied() {
        loginAsAnonymous();

        assertThrows(AuthFailException.class,
                () -> check(ClassLevelController.class, "inheritedFromClass"));
    }

    @Test
    @DisplayName("没有类级注解的类，方法级独立生效")
    void methodOnlyControllerWorks() {
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertDoesNotThrow(() -> check(MethodOnlyController.class, "onlyMethodHasAnnotation"));
    }

    @Test
    @DisplayName("类级注解标在子类时，继承自基类的方法也走类级校验")
    void classLevelAnnotationOnSubclassCoversInheritedMethod() {
        // 该方法在基类上、自身无注解；SubController 类级是 menu:view，
        // 当前身份没有任何业务码 → 403。若类级没生效，会误判为「无注解」而放行
        granted = List.of();
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertThrows(PermissionException.class,
                () -> check(SubController.class, "plainOnBaseClass"));
    }

    @Test
    @DisplayName("方法级注解标在基类的 public 方法上时，子类调用同样生效")
    void methodLevelAnnotationOnBaseClassIsInherited() {
        // declaredOnBaseClass 标了 role:view，当前身份无任何授权 → 403，
        // 说明方法级注解确实被读到了（否则会被当成「无注解」而放行）
        granted = List.of();
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertThrows(PermissionException.class,
                () -> check(SubController.class, "declaredOnBaseClass"));
    }

    @Test
    @DisplayName("子类 override 父类方法且未重复声明 @Permission 时，权限要求不丢失")
    void overrideWithoutRedeclaringKeepsParentAnnotation() {
        // 父类 overridable 标了 role:delete；子类 override 后没写注解。
        // 授权里只有 role:view → 必须 403。
        // 若解析不到父类那份注解，会被当成「无权限要求」而放行 —— fail open。
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertThrows(PermissionException.class,
                () -> check(OverrideSub.class, "overridable"));
    }

    @Test
    @DisplayName("子类 override 后拿到父类那份注解时，授权通过")
    void overridePassesWhenParentAnnotationGranted() {
        granted = List.of("role:delete");
        loginAsStaff(1L, UserInfo.PLATFORM_MERCHANT_ID);

        assertDoesNotThrow(() -> check(OverrideSub.class, "overridable"));
    }

    // ==================== 工具 ====================
    /**
     * 构造指向目标方法的连接点并驱动切面
     * <p>
     * 两个桩都要给：{@code signature.getMethod()} 给方法，
     * {@code joinPoint.getTarget()} 给<b>真实目标对象</b> ——
     * 后者是解析类级注解的依据（见 {@code resolveTargetClass}）。
     * 只给方法会让继承来的方法退回父类类型，从而测不出「子类类级注解是否生效」。
     */
    private void check(Class<?> controllerClass, String methodName) {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(noArgMethod(controllerClass, methodName));
        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(newController(controllerClass));

        aspect.checkPermission(joinPoint);
    }

    /**
     * 实例化测试用 Controller（它们有无参构造，只是为了给切面一个「目标对象」）
     */
    private static Object newController(Class<?> controllerClass) {
        try {
            var ctor = controllerClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法实例化测试 Controller: " + controllerClass.getSimpleName(), e);
        }
    }

    private static Method noArgMethod(Class<?> clazz, String name) {
        for (Method m : clazz.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 0) {
                return m;
            }
        }
        throw new IllegalArgumentException("找不到无参方法: " + clazz.getSimpleName() + "#" + name);
    }

    private void loginAsStaff(Long userId, Long merchantId) {
        bindRequest(userId == null ? null : String.valueOf(userId),
                String.valueOf(UserType.STAFF.getValue()),
                merchantId == null ? null : String.valueOf(merchantId));
    }

    private void loginAsAnonymous() {
        bindRequest(null, null, null);
    }

    /**
     * 通过 {@code RequestContextHolder} 注入登录身份 ——
     * 这正是 {@code RequestContextUtil.getCurrentUserInfo()} 的取值来源
     */
    private void bindRequest(String userId, String userType, String merchantId) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(anyString())).thenReturn(null);
        when(request.getHeader(UserContextUtils.USER_ID_HEADER)).thenReturn(userId);
        when(request.getHeader(UserContextUtils.USER_TYPE_HEADER)).thenReturn(userType);
        when(request.getHeader(UserContextUtils.MERCHANT_ID_HEADER)).thenReturn(merchantId);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}