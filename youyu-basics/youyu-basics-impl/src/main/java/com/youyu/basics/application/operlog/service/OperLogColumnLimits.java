package com.youyu.basics.application.operlog.service;

import com.youyu.basics.api.operlog.OperLogLimits;
import com.youyu.basics.domain.operlog.model.OperLog;

/**
 * 操作日志落库前兜底截断。
 * <p>
 * 列宽常量与截断算法统一由 {@link OperLogLimits}（basics-api，生产端与服务端共用）提供，
 * 这里只负责把领域模型接上；避免「生产端截 64、服务端以为 128」的两份定义漂移。
 */
final class OperLogColumnLimits {

    private OperLogColumnLimits() {
    }

    /**
     * 按列宽截断领域模型的全部字符串字段。
     */
    static void truncate(OperLog operLog) {
        operLog.setModule(OperLogLimits.truncate(operLog.getModule(), OperLogLimits.MODULE));
        operLog.setOperation(OperLogLimits.truncate(operLog.getOperation(), OperLogLimits.OPERATION));
        operLog.setMethod(OperLogLimits.truncate(operLog.getMethod(), OperLogLimits.METHOD));
        operLog.setRequestMethod(OperLogLimits.truncate(operLog.getRequestMethod(), OperLogLimits.REQUEST_METHOD));
        operLog.setRequestUri(OperLogLimits.truncate(operLog.getRequestUri(), OperLogLimits.REQUEST_URI));
        operLog.setOperatorName(OperLogLimits.truncate(operLog.getOperatorName(), OperLogLimits.OPERATOR_NAME));
        operLog.setTraceId(OperLogLimits.truncate(operLog.getTraceId(), OperLogLimits.TRACE_ID));
        operLog.setIp(OperLogLimits.truncate(operLog.getIp(), OperLogLimits.IP));
        operLog.setParams(OperLogLimits.truncate(operLog.getParams(), OperLogLimits.PARAMS));
        operLog.setErrorMsg(OperLogLimits.truncate(operLog.getErrorMsg(), OperLogLimits.ERROR_MSG));
    }
}
