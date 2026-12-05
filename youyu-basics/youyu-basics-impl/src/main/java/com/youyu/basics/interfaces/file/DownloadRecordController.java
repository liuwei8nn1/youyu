package com.youyu.basics.interfaces.file;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.file.dto.DownloadRecordPageQuery;
import com.youyu.basics.api.file.dto.DownloadRecordVO;
import com.youyu.basics.application.file.service.DownloadRecordApplicationService;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;

/**
 * 下载中心记录 REST 接口（对外）
 * <p>
 * 仅保留分页查询等对外端点。创建/更新记录等内部接口已迁到
 * {@code InternalDownloadRecordController}（{@code /internal/download-records}）。
 */
@Tag(name = "下载中心", description = "下载中心记录接口（对外）")
@RestController
@RequestMapping("/download-records")
public class DownloadRecordController {

    @Resource
    private DownloadRecordApplicationService downloadRecordApplicationService;
    /**
     * 下载中心分页查询。
     * <p>
     * <b>userId 强制取当前登录用户</b>，忽略请求体里的值：否则任何登录用户改个 userId
     * 就能翻别人的下载记录、拿到别人文件的下载地址 —— 这是越权，不是过滤条件。
     * 下载中心语义就是「我的下载」；管理端若要跨用户查，应另开带权限码的管理接口。
     */
    @Operation(summary = "下载中心分页查询")
    @PostMapping("/page")
    @Permission(Permission.LOGIN)
    public Result<Page<DownloadRecordVO>> pageQuery(ProxyRequest q, @RequestBody DownloadRecordPageQuery request) {
        request.setUserId(UserContextHolder.requireUserId());
        return downloadRecordApplicationService.pageQuery(q.getPage(), request);
    }
}