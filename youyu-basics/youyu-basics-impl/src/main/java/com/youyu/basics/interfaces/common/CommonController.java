package com.youyu.basics.interfaces.common;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.basics.api.meta.MetaDomain;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.domain.message.enums.ActionType;
import com.youyu.basics.domain.message.enums.AudienceType;
import com.youyu.basics.domain.message.enums.MessageCategory;
import com.youyu.basics.domain.message.enums.MessageKind;
import com.youyu.basics.domain.message.enums.MessageStatus;
import com.youyu.basics.domain.message.enums.SourceType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.model.EnumOption;
import com.youyu.framework.model.EnumRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 枚举元数据接口（basics 服务）。
 * <p>
 * 对外入口：{@code GET /api/basics/common/enums?types=messageKind,messageStatus}。
 * key 统一小驼峰，与 {@code EnumRegistry.options()} 的精确匹配一致。
 */
@Tag(name = "枚举元数据", description = "枚举元数据接口（basics 服务）")
@RestController
@RequestMapping("/common")
public class CommonController {

    private static final Locale[] SUPPORTED_LOCALES = { Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH };

    private static final EnumRegistry REGISTRY = buildRegistry();

    private static EnumRegistry buildRegistry() {
        EnumRegistry.Builder builder = EnumRegistry.builder();
        for (Locale locale : SUPPORTED_LOCALES) {
            builder.register(locale, "messageKind", MessageKind.CACHE);
            builder.register(locale, "messageStatus", MessageStatus.CACHE);
            builder.register(locale, "messageCategory", MessageCategory.CACHE);
            builder.register(locale, "sourceType", SourceType.CACHE);
            builder.register(locale, "audienceType", AudienceType.CACHE);
            builder.register(locale, "actionType", ActionType.CACHE);
            builder.register(locale, "metaType", MetaType.CACHE);
            builder.register(locale, "metaDomain", MetaDomain.CACHE);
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
