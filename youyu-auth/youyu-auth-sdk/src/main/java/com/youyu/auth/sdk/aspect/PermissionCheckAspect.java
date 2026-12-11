package com.youyu.auth.sdk.aspect;

import java.lang.reflect.Method;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.youyu.auth.api.model.*;
import com.youyu.auth.sdk.AuthServiceClient;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.StringUtil;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.framework.context.*;
import com.youyu.framework.context.web.util.RequestContextUtil;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.PermissionException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.jspecify.annotations.Nullable;
import org.springframework.util.ClassUtils;

/**
 * 权限检查切面
 * <p>
 * 同时拦截<b>方法级</b>和<b>类级</b>的 {@link Permission} 注解：
 * <pre>{@code
 * @Permission(Permission.STAFF)          // 类级：整个 Controller 都要员工身份
 * public class MerchantEmployeeController {
 *
 *     @Permission("employee:view")       // 方法级：覆盖类级，需要具体业务权限码
 *     public void list(...) { }
 *
 *     @Permission(Permission.LOGIN)       // 方法级覆盖类级：登录即可（如改自己的资料）
 *     public void updateSelf(...) { }
 *
 *     public void upload(...) { }         // 继承类级：仍要求员工身份
 * }
 * }</pre>
 * <b>覆盖规则</b>：方法上有 {@code @Permission} 就用方法上的，完全忽略类级；
 * 方法上没有才回落到类级。这是「就近生效」，也是最符合直觉的语义。
 * <p>
 * <b>空值 / {@link Permission#NONE} 一律跳过检查</b>（等价于「无需权限」，
 * <b>并且不校验登录</b> —— 即匿名可访问）。写成 {@code @Permission}（value 为空）
 * 属于退化用法：仍然放行，但按 <b>ERROR</b> 记账，同一方法只报一次
 * （该分支每次请求都会命中，逐次打日志会把日志刷爆、把告警打成噪音）。
 * 想表达「必须登录」请显式写 {@code @Permission(Permission.LOGIN)}。
 * <p>
 * 切面用 {@code proxyTargetClass=true}（CGLIB）代理，
 * 所以 {@code signature.getMethod()} 拿到的是目标类方法而非接口方法，
 * 类级注解从 {@code method.getDeclaringClass()} 上读。
 */
@Slf4j
@Aspect
public class PermissionCheckAspect {

    private final AuthServiceClient authServiceClient;

    /**
     * 已报过 ERROR 的退化声明（{@code 类名#方法名}）
     * <p>
     * 「value 留空」是每个请求都会命中的分支，逐次打日志会把日志刷爆，
     * 所以按声明去重：同一个违规方法在进程生命周期内只提醒一次。
     * 用 {@link ConcurrentHashMap#newKeySet()} 而非 synchronized 包装，
     * 是为了让正常请求路径上没有锁竞争。
     */
    private final Set<String> degradedDeclarations = ConcurrentHashMap.newKeySet();

    public PermissionCheckAspect(AuthServiceClient authServiceClient) {
        this.authServiceClient = authServiceClient;
    }

    /**
     * 在方法执行前检查权限
     * <p>
     * 切点同时匹配方法级（{@code @annotation}）与类级（{@code @within}）注解，
     * 二者的优先级在 {@link #resolvePermission} 里处理。
     *
     * @param joinPoint 连接点
     */
    @Before("@annotation(com.youyu.auth.api.model.Permission) "
            + "|| @within(com.youyu.auth.api.model.Permission)")
    public void checkPermission(JoinPoint joinPoint) {
        // 1. 获取方法签名
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();

        // 2. 解析生效的 @Permission（方法级优先，否则类级）
        Permission permission = resolvePermission(method, resolveTargetClass(joinPoint, method));
        if (permission == null) {
            return;
        }
        String declaredCode = permission.value();
        if (StringUtil.isEmpty(declaredCode)) {
            // 留空 = 无门槛：连下面的登录校验都不会走到，接口等于公开。
            // 属于退化写法，行为保持不变（放行），但用 ERROR 记账，同一方法只报一次。
            String declaration = method.getDeclaringClass().getSimpleName() + "#" + method.getName();
            if (degradedDeclarations.add(declaration)) {
                log.error("@Permission 缺少 value：{}.{} 已退化为「无任何校验」——匿名即可访问，连登录都不校验。"
                                + "请显式声明权限码（想表达「必须登录」就写 @Permission(Permission.LOGIN)）。",
                        method.getDeclaringClass().getSimpleName(), method.getName());
            }
            return;
        }
        if (Objects.equals(declaredCode, Permission.NONE)) {
            return;
        }

        // 3. 获取当前用户信息
        UserInfo userInfo = RequestContextUtil.getCurrentUserInfo();
        if (userInfo.isEmpty()) {
            log.warn("用户未登录，拒绝访问: {}.{}", method.getDeclaringClass().getSimpleName(), method.getName());
            // 未认证 → 401 + 401001；403 留给「已认证但无权限」
            throw new AuthFailException(I18N.msg(BaseI18nKey.NOT_LOGGED_IN));
        }

        // 4. 解析最终权限码（从 request.getParameter 获取）
        String permissionCode = PermissionCodeResolver.resolve(permission);
        UserType userType = permission.userType();

        log.debug("开始权限检查: userId={}, userType={}, merchantId={}, permissionCode={}",
                userInfo.getUserId(), userInfo.getUserType(), userInfo.getMerchantId(), permissionCode);

        // 5. 检查是否有任一权限码的权限
        if (!authServiceClient.hasPermission(userInfo, permissionCode, userType)) {
            log.warn("权限不足: userId={}, userType={}, permissionCode={}, method={}.{}",
                    userInfo.getUserId(), userInfo.getUserType(), permissionCode,
                    method.getDeclaringClass().getSimpleName(), method.getName());
            throw new PermissionException(I18N.msg(BaseI18nKey.PERMISSION_DENIED));

        } else {
            log.debug("权限检查通过: userId={}, permissionCode={}", userInfo.getUserId(), permissionCode);
        }
    }

    /**
     * 取<b>实际被调用的那个类</b>，用于解析类级注解。
     * <p>
     * <b>为什么不能直接用 {@code method.getDeclaringClass()}</b>：
     * 继承而来的方法（子类没 override）拿到的是<b>父类</b>的方法对象，
     * {@code getDeclaringClass()} 指向父类 —— 于是标在子类上的类级
     * {@code @Permission} 对继承来的方法<b>完全不可见</b>。
     * 而切点 {@code @within} 判的是「执行对象实例的类型」，它能匹配上子类，
     * 结果就是：<b>切点说该查、解析说没注解 → 静默放行</b>，一个 fail open 漏洞。
     * 两种口径必须对齐，所以这里取连接点上的真实目标对象。
     * <p>
     * CGLIB 代理下 {@code getTarget().getClass()} 是代理类，
     * 用 {@link ClassUtils#getUserClass} 剥回真实类型。
     *
     * @param joinPoint 连接点
     * @param method    目标方法
     * @return 真实的目标类型；取不到时退回方法声明类
     */
    private Class<?> resolveTargetClass(JoinPoint joinPoint, Method method) {
        Object target = joinPoint.getTarget();
        if (target == null) {
            // 没有 target（例如静态方法或某些编织场景）：只能用声明类
            return method.getDeclaringClass();
        }
        return ClassUtils.getUserClass(target.getClass());
    }

    /**
     * 解析本次调用实际生效的 {@link Permission} 注解。
     * <p>
     * <b>方法级完全覆盖类级</b>：方法上一旦写了 {@code @Permission}，就只看方法上的，
     * 不与类级合并。这样才能用一个 {@code @Permission(Permission.LOGIN)} 把某个方法
     * 从「整类都要员工身份」里单独放出来。
     * <p>
     * 两级都要<b>手动上溯继承链</b>，因为 {@link Permission} 没标 {@code @Inherited}：
     * <ul>
     *   <li>方法级：{@link Method#getAnnotation} 只看方法自己声明的那份。
     *       子类 {@code @Override} 了基类里带 {@code @Permission} 的方法时，
     *       子类那份方法对象上没有注解 —— 必须回到父类重新解析同签名方法，
     *       否则 override 一次就把权限要求悄悄弄丢了（fail open）</li>
     *   <li>类级：{@code Class#getAnnotation} 对非 {@code @Inherited} 注解不搜父类。
     *       标在 Controller 基类上的 {@code @Permission} 对子类不生效</li>
     * </ul>
     *
     * @param method      目标方法
     * @param targetClass 实际被调用的类型（见 {@link #resolveTargetClass}）
     * @return 生效的注解；既无方法级也无类级时返回 null
     */
    @Nullable
    private Permission resolvePermission(Method method, Class<?> targetClass) {
        // 1. 方法级（先自身，再沿继承链找父类的同签名方法）
        Permission onMethod = findMethodLevelAnnotation(method);
        if (onMethod != null) {
            return onMethod;
        }
        // 2. 类级（从真实目标类型沿继承链向上找）
        for (Class<?> clazz = targetClass; clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
            Permission onClass = clazz.getAnnotation(Permission.class);
            if (onClass != null) {
                return onClass;
            }
        }
        return null;
    }

    /**
     * 找方法级 {@link Permission}：自身 → 父类同签名方法
     * <p>
     * CGLIB 代理下 {@code signature.getMethod()} 拿到的已经是目标类方法，
     * 所以这里以 {@code method.getDeclaringClass()} 为起点即可。
     * 接口一并查，是为了让行为不依赖代理方式（若某处用了 JDK 代理，
     * 拿到的可能是接口方法）。
     */
    @Nullable
    private Permission findMethodLevelAnnotation(Method method) {
        for (Class<?> clazz = method.getDeclaringClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
            Permission direct = declaredMethodOf(clazz, method)
                    .map(m -> m.getAnnotation(Permission.class))
                    .orElse(null);
            if (direct != null) {
                return direct;
            }
            for (Class<?> iface : clazz.getInterfaces()) {
                Permission onIface = declaredMethodOf(iface, method)
                        .map(m -> m.getAnnotation(Permission.class))
                        .orElse(null);
                if (onIface != null) {
                    return onIface;
                }
            }
        }
        return null;
    }

    /**
     * 在指定类型上取同签名的方法，取不到返回空
     */
    private Optional<Method> declaredMethodOf(Class<?> clazz, Method method) {
        try {
            return Optional.of(clazz.getDeclaredMethod(method.getName(), method.getParameterTypes()));
        } catch (NoSuchMethodException e) {
            return Optional.empty();
        }
    }
}