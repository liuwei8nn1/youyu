package com.youyu.basics.application.operlog.service;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.application.operlog.converter.OperLogMessageConverter;
import com.youyu.basics.application.operlog.dto.OperLogPageQuery;
import com.youyu.basics.application.operlog.export.OperLogExportProvider;
import com.youyu.basics.domain.operlog.model.OperLog;
import com.youyu.basics.domain.operlog.query.OperLogQuery;
import com.youyu.basics.domain.operlog.repository.OperLogRepository;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.provider.ExportDataProvider;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 操作日志应用服务。
 * <p>
 * 审计日志无领域不变量，不做充血模型：内部接口 {@code record()} 落库、管理端 {@code pageQuery()} 查询。
 * 只依赖 domain 层的仓储接口，不感知 DO / 具体实现；VO 转换由 interfaces 层负责。
 */
@Slf4j
@Service
public class OperLogApplicationService {

    @Resource
    private OperLogRepository operLogRepository;

    /**
     * 写入操作日志（由内部 Feign 接口 {@code POST /internal/oper-logs} 调用）。
     * <p>
     * 调用方可能没有登录上下文（定时任务 / 异步线程 / 无鉴权的内部调用），
     * 仓储层对「无商户上下文」是 fail closed 的，因此显式声明平台身份放行；
     * 日志的 {@code merchant_id} 取自消息体（生产端已按操作人上下文填好），
     * 平台身份只用于放行写入，不会覆盖消息里的商户归属。
     */
    public void record(OperLogMessage message) {
        if (message == null) {
            log.warn("[oper-log] 收到空消息，跳过落库");
            return;
        }
        MerchantContextHolder.runAsPlatform(() -> doRecord(message));
    }

    private void doRecord(OperLogMessage message) {
        OperLog operLog = OperLogMessageConverter.INSTANCE.toModel(message);
        normalize(operLog);
        operLogRepository.save(operLog);
        log.info("[oper-log] 操作日志落库: module={}, operation={}, operatorId={}, status={}, operTime={}",
                operLog.getModule(), operLog.getOperation(), operLog.getOperatorId(),
                operLog.getStatus(), operLog.getOperTime());
    }

    /**
     * 分页查询操作日志（返回领域模型，由 interfaces 层转 VO）。
     */
    public Page<OperLog> pageQuery(Page<?> page, OperLogPageQuery request) {
        return operLogRepository.pageQuery(page, toQuery(request));
    }

    /**
     * 导出数据源（与分页查询共用同一套筛选条件）。
     */
    public ExportDataProvider<?> newExportProvider(OperLogPageQuery request) {
        return new OperLogExportProvider(toQuery(request), operLogRepository);
    }

    private OperLogQuery toQuery(OperLogPageQuery request) {
        OperLogQuery query = new OperLogQuery();
        query.setModule(request.getModule());
        query.setOperatorId(request.getOperatorId());
        query.setOperatorType(request.getOperatorType());
        query.setStatus(request.getStatus());
        query.setIp(request.getIp());
        query.setStartTime(request.getStartTime());
        query.setEndTime(request.getEndTime());
        return query;
    }

    /**
     * 服务端兜底：补默认值 + 按列宽截断（防止绕过 SDK 直接调接口的消息把插入撑爆）。
     */
    private void normalize(OperLog operLog) {
        if (operLog.getOperTime() == null) {
            operLog.setOperTime(LocalDateTime.now());
        }
        if (operLog.getStatus() == null) {
            operLog.setStatus(OperLogMessage.STATUS_SUCCESS);
        }
        OperLogColumnLimits.truncate(operLog);
    }
}
