package com.youyu.basics.interfaces.operlog;

import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.operlog.service.OperLogApplicationService;
import com.youyu.basics.application.operlog.dto.OperLogPageQuery;
import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.interfaces.operlog.converter.OperLogConverter;
import com.youyu.basics.interfaces.operlog.vo.OperLogVO;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作日志 REST 接口（管理端查询）。
 * <p>
 * 权限使用 {@code STAFF}：平台员工看全平台，商户员工只能看本商户
 * （商户边界由仓储层的 {@code MerchantScopedRepositoryImpl} 强制追加）。
 */
@RestController
@RequestMapping("/oper-logs")
@RequiredArgsConstructor
public class OperLogController {

    private final OperLogApplicationService operLogApplicationService;

    /**
     * 操作日志分页查询。
     */
    @PostMapping("/page")
    @Permission(Permission.STAFF)
    public Result<Page<OperLogVO>> page(ProxyRequest q, @RequestBody OperLogPageQuery request) {
        Page<OperLog> page = operLogApplicationService.pageQuery(q.getPage(), request);
        return Result.success(page.transform(OperLogConverter.INSTANCE::toVO));
    }
}
