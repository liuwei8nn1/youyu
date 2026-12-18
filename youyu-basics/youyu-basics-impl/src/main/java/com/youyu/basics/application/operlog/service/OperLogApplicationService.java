package com.youyu.basics.application.operlog.service;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.application.operlog.converter.OperLogMessageConverter;
import com.youyu.basics.application.operlog.converter.OperLogQueryConverter;
import com.youyu.basics.application.operlog.dto.OperLogPageQuery;
import com.youyu.basics.application.operlog.export.OperLogExportProvider;
import com.youyu.basics.domain.operlog.model.OperLog;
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
     * 仓储层对「无商户上下文」是 fail closed 的，因此用消息体的商户号显式声明作用域
     * （{@code runAsMerchant}，不是 {@code runWithoutTenantScope}——后者没有当前商户，写入会被拒）；
     * 日志的 {@code merchant_id} 取自消息体（生产端已按操作人上下文填好），
     * 消息体没有归属时按平台号 0 落库。
     */
    public void record(OperLogMessage message) {
        if (message == null) {
            log.warn("[oper-log] 收到空消息，跳过落库");
            return;
        }
        // 审计日志也属于租户表（MerchantScoped）：用消息体里的商户号声明作用域，自动填充写入的归属才和实际操作人一致。
        // 不能用 runWithoutTenantScope：它让 currentMerchantId() 变成 null，租户表插入会被自动填充 fail closed 拒绝。
        Long merchantId = message.getMerchantId();
        if (merchantId == null) {
            // 消息体没有商户归属（顾客/无上下文的系统调用）：按平台号 0 落库，审计事实不丢弃
            merchantId = MerchantContextHolder.PLATFORM_MERCHANT_ID;
        }
        MerchantContextHolder.runAsMerchant(merchantId, () -> doRecord(message));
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
        return operLogRepository.pageQuery(page, OperLogQueryConverter.INSTANCE.toQuery(request));
    }

    /**
     * 导出数据源（与分页查询共用同一套筛选条件）。
     */
    public ExportDataProvider<?> newExportProvider(OperLogPageQuery request) {
        return new OperLogExportProvider(
                OperLogQueryConverter.INSTANCE.toQuery(request), operLogRepository);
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
