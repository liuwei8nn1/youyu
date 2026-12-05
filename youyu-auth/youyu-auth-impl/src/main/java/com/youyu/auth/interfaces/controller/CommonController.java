package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.youyu.auth.api.model.MenuType;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.enums.EnableStatus;
import com.youyu.common.enums.MqCompensationService;
import com.youyu.common.enums.RoleScope;
import com.youyu.common.enums.TerminalCategory;
import com.youyu.common.enums.TerminalType;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.model.EnumOption;
import com.youyu.framework.model.EnumRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 枚举元数据接口
 * <p>
 * 管理端下拉、状态翻译统一从这里取，不在前端硬编码枚举值。
 * <p>
 * 对外入口：{@code GET /api/auth/common/enums?types=menuType,userType}。
 * 每个服务维护自己的枚举白名单；{@code types} 为空时返回本服务全部枚举。
 * <p>
 * <b>key 统一小驼峰</b>：{@code EnumRegistry.options()} 用 {@code Map.get(key)} 精确匹配，
 * 写成 {@code MenuType} 会静默返回空。
 *
 * @author LiuWei
 * @since 2026/10/23
 */
@Tag(name = "枚举元数据", description = "枚举元数据接口")
@RestController
@RequestMapping("/common")
public class CommonController {

    private static final Locale[] SUPPORTED_LOCALES = { Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH };

    private static final EnumRegistry REGISTRY = buildRegistry();

    private static EnumRegistry buildRegistry() {
        EnumRegistry.Builder builder = EnumRegistry.builder();
        for (Locale locale : SUPPORTED_LOCALES) {
            builder.register(locale, "menuType", MenuType.CACHE);
            builder.register(locale, "userType", UserType.CACHE);
            builder.register(locale, "enableStatus", EnableStatus.CACHE);
            builder.register(locale, "roleScope", RoleScope.CACHE);
            builder.register(locale, "terminalCategory", TerminalCategory.CACHE);
            builder.register(locale, "terminalType", TerminalType.CACHE);
            builder.register(locale, "mqCompensationService", MqCompensationService.CACHE);
        }
        return builder.build();
    }

    @Operation(summary = "查询本服务的枚举元数据（下拉与状态翻译）")
    @GetMapping("/enums")
    @Permission(Permission.LOGIN)
    public Result<Map<String, List<EnumOption>>> enums(ProxyRequest q,
            @RequestParam(name = "types", required = false) String types) {
        return Result.success(REGISTRY.options(types, q.getLocale()));
    }
}
