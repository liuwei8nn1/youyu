package com.youyu.auth.api.model;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.*;

/**
 * 权限码解析工具类(基于 request.getParameter)
 * <p>
 * 根据 @Permission 和 @Menu 注解动态构建最终权限码
 * <p>
 * 匹配规则(按优先级):
 * <ol>
 *   <li><b>显式 {@code @Menu} 优先</b>: 匹配上直接用它的 value，无视 {@link Permission#export()}</li>
 *   <li><b>导出请求</b>: 当 {@code export()=true} 且请求带 {@code export=1}，
 *       返回 {@code value + ":export"}</li>
 *   <li><b>默认</b>: 基础权限码 {@code value}</li>
 * </ol>
 * Menu 内部规则:
 * <ul>
 *   <li>Menu 有 value: 直接使用该 value 作为权限码</li>
 *   <li>Menu 没有 value: 使用 {@code @Permission} 的 value + {@code "-"} + suffix；
 *       suffix 为空（默认）时<b>不拼</b>，直接返回 value</li>
 *   <li>args 匹配(从 HttpServletRequest 获取参数):</li>
 *   <li>- { "id", "*" } - request.getParameter("id") 有任意非空值</li>
 *   <li>- { "id", "" } - request.getParameter("id") 为空或 null（<b>参数缺失也算空</b>）</li>
 *   <li>- { "type", "1" } - request.getParameter("type") 等于 "1"</li>
 * </ul>
 * 注意 {@code {"id", ""}} 的语义是「id 为空时命中」，因此它<b>不能</b>用来表达
 * 「id 必须有值」，也构造不出「所有 menu 都不匹配」的场景 —— 要用 {@code "*"} 或精确值。
 * <p>
 * 注意: 权限相关参数应放在 URL query string 或 form data 中,不要放在 @RequestBody 的 JSON 里
 */
public class PermissionCodeResolver {

    /** 导出权限码后缀，纯追加，不解析原有段数 */
    public static final String EXPORT_SUFFIX = ":export";

    /**
     * 请求参数名：是否导出。与 {@code ExportInterceptor.PARAM_EXPORT} 保持一致，
     * 此处独立定义是为了让 auth-api 不依赖 framework 的导出包。
     */
    private static final String PARAM_EXPORT = "export";

    /**
     * 解析方法上的权限码
     *
     * @param permission @Permission 注解
     * @return 权限码(多个时返回匹配的第一个)
     */
    public static String resolve(Permission permission) {
        // 1. 获取基础权限码
        String baseCode = permission.value();

        HttpServletRequest request = getCurrentRequest();

        // 2. 显式 @Menu 优先：声明了什么就用什么，不做任何推导
        Menu[] menus = permission.menus();
        if (request != null && menus != null && menus.length > 0) {
            for (Menu menu : menus) {
                String permissionCode = matchAndResolve(menu, baseCode, request);
                if (permissionCode != null && !permissionCode.isEmpty()) {
                    return permissionCode;
                }
            }
        }

        // 3. 导出请求：按声明追加后缀（纯拼接，不关心 value 是几段）
        if (permission.export() && isExportRequest(request)) {
            return baseCode + EXPORT_SUFFIX;
        }

        // 4. 默认返回基础权限码
        return baseCode;
    }

    /**
     * 判断当前请求是否为导出请求（{@code export=1} 或 {@code export=true}）。
     * <p>
     * 口径与 {@code ExportInterceptor} 一致；request 为空时视为非导出。
     */
    private static boolean isExportRequest(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String value = request.getParameter(PARAM_EXPORT);
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    /**
     * 匹配并解析单个 Menu 的权限码
     *
     * @param menu     Menu 注解
     * @param baseCode 基础权限码
     * @param request  HTTP 请求
     * @return 匹配到的权限码，不匹配返回 null
     */
    private static String matchAndResolve(Menu menu, String baseCode, HttpServletRequest request) {
        // 1. 检查 args 是否匹配
        if (!matchArgs(menu.args(), request)) {
            return null;
        }

        // 2. 如果 Menu 有 value，直接使用
        if (menu.value() != null && !menu.value().isEmpty()) {
            return menu.value();
        }

        // 3. 如果 Menu 没有 value，使用 baseCode + suffix
        String suffix = menu.suffix();
        if (suffix == null || suffix.isBlank()) {
            // 没有配置 suffix（默认空串），直接使用 baseCode
            return baseCode;
        }

        // 拼接权限码
        return baseCode + "-" + suffix;
    }

    /**
     * 检查 args 是否匹配当前请求参数
     *
     * @param argsConfig args 配置，如 { "id", "*" }
     * @param request    HTTP 请求
     * @return 是否匹配
     */
    private static boolean matchArgs(String[] argsConfig, HttpServletRequest request) {
        // 没有配置 args，表示无条件匹配
        if (argsConfig == null || argsConfig.length == 0) {
            return true;
        }

        // args 配置必须是成对的: { paramName, expectedValue }
        for (int i = 0; i < argsConfig.length; i += 2) {
            if (i + 1 >= argsConfig.length) {
                break;
            }

            String paramName = argsConfig[i];
            String expectedValue = argsConfig[i + 1];

            // 从 request 获取参数值
            String actualValue = request.getParameter(paramName);

            // 匹配规则
            if (!matchValue(actualValue, expectedValue)) {
                return false;
            }
        }

        return true;
    }

    /**
     * 匹配参数值
     *
     * @param actualValue   实际参数值
     * @param expectedValue 期望值 (* 表示任意非空, "" 表示空, 其他表示精确匹配)
     * @return 是否匹配
     */
    private static boolean matchValue(String actualValue, String expectedValue) {
        // "*" 表示任意非空值
        if ("*".equals(expectedValue)) {
            return actualValue != null && !actualValue.trim().isEmpty();
        }

        // "" 表示空值
        if ("".equals(expectedValue)) {
            return actualValue == null || actualValue.trim().isEmpty();
        }

        // 精确匹配
        if (actualValue == null) {
            return false;
        }

        return expectedValue.equals(actualValue);
    }

    /**
     * 获取当前 HTTP 请求
     *
     * @return HttpServletRequest，如果不在请求上下文中则返回 null
     */
    private static HttpServletRequest getCurrentRequest() {
        try {
            ServletRequestAttributes attributes = 
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            return attributes != null ? attributes.getRequest() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
