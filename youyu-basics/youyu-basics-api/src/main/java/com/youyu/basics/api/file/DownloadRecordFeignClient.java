package com.youyu.basics.api.file;

import com.youyu.basics.api.file.dto.*;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 下载中心记录 Feign 客户端（服务间调用）
 * <p>
 * 仅暴露异步导出任务所需的 {@code create/mark-success/mark-fail} 三个内部端点。
 * {@code pageQuery} 是对外分页查询，由 {@code DownloadRecordController} 经网关提供，
 * 不走 Feign。
 */
@FeignClient(name = "basics-service", contextId = "downloadRecordFeignClient", path = "/internal/download-records", url = "${service.url.basics-service:}")
public interface DownloadRecordFeignClient extends DownloadRecordServiceApi {

    @Override
    @PostMapping
    Result<String> create(@RequestBody DownloadRecordRequest request);

    @Override
    @PostMapping("/mark-success")
    Result<Boolean> markSuccess(@RequestBody DownloadRecordMarkSuccessRequest request);

    @Override
    @PostMapping("/mark-fail")
    Result<Boolean> markFail(@RequestBody DownloadRecordMarkFailRequest request);
}