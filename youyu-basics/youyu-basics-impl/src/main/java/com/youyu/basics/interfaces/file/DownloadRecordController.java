package com.youyu.basics.interfaces.file;

import com.youyu.basics.api.file.DownloadRecordServiceApi;
import com.youyu.basics.api.file.dto.*;
import com.youyu.basics.application.file.DownloadRecordApplicationService;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 下载中心记录 REST 接口
 */
@RestController
@RequestMapping("/api/v1/download-records")
@RequiredArgsConstructor
public class DownloadRecordController implements DownloadRecordServiceApi {

    private final DownloadRecordApplicationService downloadRecordApplicationService;

    @Override
    @PostMapping
    public Result<String> create(@RequestBody DownloadRecordRequest request) {
        return downloadRecordApplicationService.create(request);
    }

    @Override
    @PostMapping("/mark-success")
    public Result<Boolean> markSuccess(@RequestBody DownloadRecordMarkSuccessRequest request) {
        return downloadRecordApplicationService.markSuccess(request);
    }

    @Override
    @PostMapping("/mark-fail")
    public Result<Boolean> markFail(@RequestBody DownloadRecordMarkFailRequest request) {
        return downloadRecordApplicationService.markFail(request);
    }

    /**
     * 下载中心分页查询。
     */
    @PostMapping("/page")
    public Result<Page<DownloadRecordVO>> pageQuery(ProxyRequest q, @RequestBody DownloadRecordPageQuery request) {
        return downloadRecordApplicationService.pageQuery(q.getPage(), request);
    }
}
