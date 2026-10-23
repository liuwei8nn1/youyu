package com.youyu.basics.interfaces.file.internal;

import com.youyu.basics.api.file.DownloadRecordServiceApi;
import com.youyu.basics.api.file.dto.DownloadRecordMarkFailRequest;
import com.youyu.basics.api.file.dto.DownloadRecordMarkSuccessRequest;
import com.youyu.basics.api.file.dto.DownloadRecordRequest;
import com.youyu.basics.application.file.DownloadRecordApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 下载中心记录内部接口（Feign 服务间调用）
 * <p>
 * 实现的是服务端契约 {@link DownloadRecordServiceApi}，而不是客户端代理
 * {@code DownloadRecordFeignClient}：Feign 注解与服务名/地址属于消费端的出站适配器。
 * <p>
 * <b>不要加 {@code @Permission}</b>：由框架异步导出任务在无请求上下文的线程里调用。
 * 隔离靠网关不路由 {@code /internal/**}。
 */
@RestController
@RequestMapping("/internal/download-records")
@RequiredArgsConstructor
public class InternalDownloadRecordController implements DownloadRecordServiceApi {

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
}