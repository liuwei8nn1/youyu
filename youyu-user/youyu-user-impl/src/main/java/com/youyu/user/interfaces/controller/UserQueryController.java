package com.youyu.user.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.interceptor.ExportContextHolder;
import com.youyu.user.application.dto.UserQueryRequest;
import com.youyu.user.application.service.UserQueryApplicationService;
import com.youyu.user.domain.model.UserProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 用户列表查询控制器（对外）
 * <p>
 * 仅保留「需要登录用户」的能力。原先混在一起的 8 个纯内部接口
 * （by-username / by-phone / by-email / default-address / check-* / create-profile）
 * 已迁至 {@code interfaces/controller/internal/UserInternalController}，
 * 路径改为 {@code /internal/user/**}。
 * <p>
 * 为什么内部接口不放这里：Feign 调用不带 {@code YY-User-Id}，
 * 框架层解析出的 {@code UserInfo} 为 {@code EMPTY}，任何 {@code @Permission}
 * 都会因 fail closed 而 403。隔离靠「网关不路由 {@code /internal/**}」，
 * 不靠权限注解。
 *
 * @author LiuWei
 * @since 2026/4/23
 */
@Slf4j
@Tag(name = "用户列表查询", description = "用户列表查询（对外）")
@RestController
@RequestMapping("/user")
@Permission(Permission.STAFF)
public class UserQueryController {

    @Resource
    private UserQueryApplicationService userQueryApplicationService;
    /**
     * 用户列表查询
     * <a href="http://localhost:9005/user/list?export=1&async=1">export async</a>
     * <a href="http://localhost:9005/user/list?export=1">export sync</a>
     * <p>
     * 支持导出：前端携带 {@code export=1} 时，走导出链路（同步流式 / 异步提交任务）。
     * 导出请求下业务只登记数据源 {@link com.youyu.framework.export.provider.ExportDataProvider}，
     * 由框架代管 count 上限检查 + 分批取数，不再全量查询占内存。
     */
    @Operation(summary = "用户列表查询")
    @GetMapping("/list")
    @Export(i18nPrefix = "export.userProfile.", filename = "用户资料", type = "user",
            value = "username,nickname,phone,email,gender,birthday",
            format = ExportFormat.CSV)
    public Result<Page<UserProfile>> list(ProxyRequest q, UserQueryRequest request) {
        // 导出请求：登记数据源，框架 count 上限检查 + 分批取数（此处不真正查询）
        if (ExportContextHolder.isExportRequest(q.getRequest())) {
            ExportContextHolder.setProvider(q.getRequest(),
                    userQueryApplicationService.newExportProvider(request));
            return Result.success();
        }
        // 普通请求：原样分页
        return Result.success(userQueryApplicationService.list(q.getPage(), request));
    }
}
