package com.youyu.basics.api.file;

import com.youyu.basics.api.file.dto.*;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 下载中心记录 Feign 客户端
 */
@FeignClient(name = "basics-service", contextId = "downloadRecordFeignClient", path = "/api/v1/download-records", url = "${service.url.basics-service:}")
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

    /**
     * 下载中心分页查询。
     */
    @PostMapping("/page")
    Result<DownloadRecordPageVO> pageQuery(@RequestBody DownloadRecordPageQuery query);
}
