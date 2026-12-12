package com.youyu.basics.sdk.operlog;

import com.youyu.basics.api.operlog.OperLogLimits;
import com.youyu.basics.api.operlog.OperLogServiceApi;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.model.Result;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.web.util.RequestContextUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;

/**
 * 操作日志发布器（basics 操作日志客户端）。
 * <p>
 * 业务侧在需要记录审计日志的关键动作处显式调用 {@link #publish(OperLogMessage)}，
 * 内部经内部 Feign 接口同步写入 basics，由 basics 落库 {@code yy_oper_log}；
 * 业务方无需关注落库细节。
 * <p>
 * <b>规则</b>：
 * <ul>
 *   <li><b>上下文自动补齐</b>：操作时间、TraceId、IP、请求方法/路径、操作人（sid / 类型 / 用户名）、商户ID
 *       默认从当前请求上下文取，调用方只需写 {@code module} / {@code operation}，显式赋值优先</li>
 *   <li><b>事务边界</b>：在事务中调用时注册 {@code afterCommit}，业务回滚不会留下「成功」日志</li>
 *   <li><b>长度与脱敏</b>：字段按 {@link OperLogLimits} 截断，{@code params} 建议用
 *       {@link OperLogParams#of(Object)} 生成</li>
 *   <li><b>不阻断业务</b>：写入失败只记错误日志，不抛异常（审计日志不能拖垮主流程）</li>
 * </ul>
 * 使用示例：
 * <pre>{@code
 * operLogPublisher.publish(OperLogMessage.builder()
 *         .module("product")
 *         .operation("创建商品")
 *         .params(OperLogParams.of(Map.of("productId", productId)))
 *         .build());
 * }</pre>
 * <p>
 * 同步调用是刻意的：操作日志写入量小（管理端动作），不值得为它引入 MQ 的运维与排查成本。
 * 若将来写入量显著上升或需要「至少一次送达」，在 SDK 内部换成 MQ 实现即可，业务代码不变。
 */
@Slf4j
public class OperLogPublisher {

    /** 底层传输实现：当前为 Feign，未来可替换为 MQ 而不影响调用方 */
    @Nullable
    private final OperLogServiceApi client;

    public OperLogPublisher(@Nullable OperLogServiceApi client) {
        this.client = client;
    }

    /**
     * 发布一条操作日志。
     * <p>
     * 事务中调用会延迟到提交后发送；无事务则立即发送。
     *
     * @param message 操作日志消息，至少应包含 {@code module} 与 {@code operation}
     */
    public void publish(OperLogMessage message) {
        if (message == null) {
            log.warn("[oper-log] 忽略空的操作日志消息");
            return;
        }
        OperLogMessage enriched = enrich(message);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doSend(enriched);
                }
            });
        } else {
            doSend(enriched);
        }
    }

    /**
     * 从当前请求上下文补齐字段（显式赋值优先），并做长度截断。
     */
    private OperLogMessage enrich(OperLogMessage source) {
        OperLogMessage message = source.toBuilder().build();

        if (message.getOperTime() == null) {
            message.setOperTime(LocalDateTime.now());
        }
        if (message.getStatus() == null) {
            message.setStatus(OperLogMessage.STATUS_SUCCESS);
        }

        // 操作人身份：必须取 sid（yy_user_identity.id），不是 userId
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (message.getOperatorId() == null) {
            message.setOperatorId(userInfo.getSid());
        }
        if (message.getOperatorType() == null) {
            message.setOperatorType(userInfo.getUserType());
        }
        if (StringUtil.isBlank(message.getOperatorName())) {
            message.setOperatorName(userInfo.getUsername());
        }
        // 商户归属跟当前边界走：商户员工是本商户、平台自营是 0；
        // 顾客与跨商户（null）没有归属，保留调用方显式指定的值
        Long currentMerchantId = MerchantContextHolder.currentMerchantId();
        if (currentMerchantId != null) {
            message.setMerchantId(currentMerchantId);
        }

        if (StringUtil.isBlank(message.getTraceId())) {
            String fullTraceId = TraceIdGenerator.getCurFullTraceId();
            message.setTraceId(fullTraceId == null ? null : TraceIdGenerator.parseRootTraceId(fullTraceId));
        }
        if (StringUtil.isBlank(message.getIp())) {
            message.setIp(RequestContextUtil.getCurrentClientIp());
        }

        HttpServletRequest request = RequestContextUtil.getCurrentRequest();
        if (request != null) {
            if (StringUtil.isBlank(message.getRequestMethod())) {
                message.setRequestMethod(request.getMethod());
            }
            if (StringUtil.isBlank(message.getRequestUri())) {
                message.setRequestUri(request.getRequestURI());
            }
        }

        if (StringUtil.isBlank(message.getModule())) {
            log.warn("[oper-log] 操作日志未指定 module，operation={}", message.getOperation());
        }
        if (StringUtil.isBlank(message.getOperation())) {
            log.warn("[oper-log] 操作日志未指定 operation，module={}", message.getModule());
        }

        OperLogLimits.truncate(message);
        return message;
    }

    private void doSend(OperLogMessage message) {
        if (client == null) {
            // 没有实现（没声明客户端 / 没配地址）时不静默丢弃：
            // 把这次审计意图写进应用日志，至少事后能在日志里查到「谁在什么时候想做什么」
            log.warn("[oper-log] 未落库（没有 OperLogServiceApi 实现），仅应用日志留痕: "
                            + "module={}, operation={}, operator={}, params={}",
                    message.getModule(), message.getOperation(),
                    message.getOperatorName(), message.getParams());
            return;
        }
        try {
            Result<Boolean> result = client.record(message);
            if (result == null || !result.isSuccess()) {
                log.error("[oper-log] 操作日志写入失败: module={}, operation={}, result={}",
                        message.getModule(), message.getOperation(), result);
            }
        } catch (Exception e) {
            // 审计日志失败不能影响业务主流程
            log.error("[oper-log] 操作日志写入异常: module={}, operation={}",
                    message.getModule(), message.getOperation(), e);
        }
    }
}
