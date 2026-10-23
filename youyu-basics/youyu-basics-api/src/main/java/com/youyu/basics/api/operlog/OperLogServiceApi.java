package com.youyu.basics.api.operlog;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.model.Result;

/**
 * 操作日志写入接口（服务间调用契约）。
 * <p>
 * 业务服务通过 {@code youyu-basics-sdk} 的 {@code OperLogPublisher} 调用本接口；
 * 发布器负责补全操作人 / 请求上下文、脱敏、截断与事务提交后发送，
 * 业务侧只需给出 {@code module} 与 {@code operation}。
 * <p>
 * 管理端查询能力（{@code POST /oper-logs/page}）由 basics 对外提供，不走本接口。
 */
public interface OperLogServiceApi {

    /** 内部写入接口路径（服务端 Controller 与 Feign 客户端共用，避免两处硬编码漂移） */
    String PATH = "/internal/oper-logs";

    /**
     * 写入一条操作日志。
     * <p>
     * 只声明用例契约，不绑定传输方式：Feign 注解在 {@link OperLogFeignClient}，
     * 服务端路由在 {@code InternalOperLogController}。
     *
     * @param message 操作日志消息（module / operation 必填，其余字段可由发布器补齐）
     * @return 写入结果
     */
    Result<Boolean> record(OperLogMessage message);
}
