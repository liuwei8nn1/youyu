package com.youyu.basics.interfaces.operlog.internal;

import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.application.operlog.service.OperLogApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作日志内部写入接口（Feign 服务间调用）。
 * <p>
 * <b>不要加 {@code @Permission}</b>：调用方可能没有登录上下文（定时任务 / 异步线程），
 * 日志的商户归属由消息体决定。隔离靠网关不路由 {@code /internal/**}。
 * <p>
 * 管理端查询走 {@code OperLogController}（{@code POST /oper-logs/page}），两者刻意分开。
 */
@RestController
@RequestMapping(OperLogServiceApi.PATH)
@RequiredArgsConstructor
public class InternalOperLogController implements OperLogServiceApi {

    private final OperLogApplicationService operLogApplicationService;

    @Override
    @PostMapping
    public Result<Boolean> record(@RequestBody OperLogMessage message) {
        operLogApplicationService.record(message);
        return Result.success(Boolean.TRUE);
    }
}
