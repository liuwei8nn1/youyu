package com.youyu.basics.interfaces.file;

import com.youyu.auth.api.model.Permission;
import com.youyu.basics.api.file.dto.DownloadRecordPageQuery;
import com.youyu.basics.api.file.dto.DownloadRecordVO;
import com.youyu.basics.application.file.DownloadRecordApplicationService;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 下载中心记录 REST 接口（对外）
 * <p>
 * 仅保留分页查询等对外端点。创建/更新记录等内部接口已迁到
 * {@code InternalDownloadRecordController}（{@code /internal/download-records}）。
 */
@RestController
@RequestMapping("/download-records")
@RequiredArgsConstructor
public class DownloadRecordController {

    private final DownloadRecordApplicationService downloadRecordApplicationService;

    /**
     * 下载中心分页查询。
     */
    @PostMapping("/page")
    @Permission(Permission.LOGIN)
    public Result<Page<DownloadRecordVO>> pageQuery(ProxyRequest q, @RequestBody DownloadRecordPageQuery request) {
        return downloadRecordApplicationService.pageQuery(q.getPage(), request);
    }
}