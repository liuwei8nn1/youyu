package com.youyu.basics.interfaces.operlog;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.operlog.service.OperLogApplicationService;
import com.youyu.basics.application.operlog.dto.OperLogPageQuery;
import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.interfaces.operlog.converter.OperLogConverter;
import com.youyu.basics.interfaces.operlog.vo.OperLogVO;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.interceptor.ExportContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 操作日志 REST 接口（管理端查询 / 导出）。
 * <p>
 * 权限码 {@code operlog:view}（导出追加为 {@code operlog:view:export}）：
 * 平台员工看全平台，商户员工只能看本商户
 * （商户边界由仓储层的 {@code MerchantScopedRepositoryImpl} 强制追加）。
 */
@Tag(name = "操作日志", description = "操作日志查询 / 导出（管理端）")
@RestController
@RequestMapping("/oper-logs")
public class OperLogController {

    @Resource
    private OperLogApplicationService operLogApplicationService;
    /**
     * 操作日志分页查询 / 导出（CSV）。
     * <p>
     * 查询与导出共用同一接口：导出时前端额外带 {@code export=1}，
     * 权限码由 {@code operlog:view} 追加为 {@code operlog:view:export}，
     * 数据由 provider 分批取数并受框架行数上限保护。
     */
    @Operation(summary = "操作日志分页查询 / 导出（CSV）")
    @PostMapping("/page")
    @Permission(value = "operlog:view", userType = UserType.STAFF, export = true)
    @Export(i18nPrefix = "export.operlog.", filename = "操作日志", type = "system", subType = "oper_log_export",
            value = "operTime,operatorName,operatorTypeLabel,module,operation,requestMethod,requestUri,ip,statusLabel,costTime,errorMsg")
    public Result<Page<OperLogVO>> page(HttpServletRequest httpRequest,
                                        ProxyRequest q,
                                        @RequestBody OperLogPageQuery request) {
        if (ExportContextHolder.isExportRequest(httpRequest)) {
            ExportContextHolder.setProvider(httpRequest, operLogApplicationService.newExportProvider(request));
            return Result.<Page<OperLogVO>>success(null);
        }
        Page<OperLog> page = operLogApplicationService.pageQuery(q.getPage(), request);
        return Result.success(page.transform(OperLogConverter.INSTANCE::toVO));
    }
}
