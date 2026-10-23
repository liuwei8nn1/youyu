package com.youyu.basics.api.operlog;

import com.youyu.basics.api.operlog.dto.OperLogMessage;

/**
 * 操作日志字段长度上限（契约的一部分，生产端与服务端共用）。
 * <p>
 * 常量与 {@code yy_oper_log} 的列宽对齐，两处用途：
 * <ol>
 *   <li><b>生产端</b>（basics-sdk）：控制单次请求体大小，避免超长参数拖慢 / 撑爆内部调用</li>
 *   <li><b>服务端</b>（basics-impl）：落库前兜底截断，防止绕过 SDK 直接调内部接口的消息撑爆插入</li>
 * </ol>
 * 常量只此一份：改表结构时改这里，两侧同时生效。
 */
public final class OperLogLimits {

    /** 对应 module VARCHAR(64) */
    public static final int MODULE = 64;
    /** 对应 operation VARCHAR(255) */
    public static final int OPERATION = 255;
    /** 对应 method VARCHAR(255) */
    public static final int METHOD = 255;
    /** 对应 request_method VARCHAR(16) */
    public static final int REQUEST_METHOD = 16;
    /** 对应 request_uri VARCHAR(255) */
    public static final int REQUEST_URI = 255;
    /** 对应 operator_name VARCHAR(64) */
    public static final int OPERATOR_NAME = 64;
    /** 对应 trace_id VARCHAR(64) */
    public static final int TRACE_ID = 64;
    /** 对应 ip VARCHAR(64) */
    public static final int IP = 64;
    /** 对应 error_msg VARCHAR(1024) */
    public static final int ERROR_MSG = 1024;
    /** params TEXT；此处限长是为了控制请求体大小，而不是 DB 列宽 */
    public static final int PARAMS = 20_000;

    private static final String ELLIPSIS = "...";

    private OperLogLimits() {
    }

    /**
     * 按字符数截断超长字符串，保留省略号。
     *
     * @param value 原值
     * @param max   最大长度（含省略号）
     * @return 截断后的值；入参为 null 时返回 null
     */
    public static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        if (max <= ELLIPSIS.length()) {
            return value.substring(0, Math.max(max, 0));
        }
        return value.substring(0, max - ELLIPSIS.length()) + ELLIPSIS;
    }

    /**
     * 截断消息中的全部字符串字段。
     */
    public static void truncate(OperLogMessage message) {
        message.setModule(truncate(message.getModule(), MODULE));
        message.setOperation(truncate(message.getOperation(), OPERATION));
        message.setMethod(truncate(message.getMethod(), METHOD));
        message.setRequestMethod(truncate(message.getRequestMethod(), REQUEST_METHOD));
        message.setRequestUri(truncate(message.getRequestUri(), REQUEST_URI));
        message.setOperatorName(truncate(message.getOperatorName(), OPERATOR_NAME));
        message.setTraceId(truncate(message.getTraceId(), TRACE_ID));
        message.setIp(truncate(message.getIp(), IP));
        message.setParams(truncate(message.getParams(), PARAMS));
        message.setErrorMsg(truncate(message.getErrorMsg(), ERROR_MSG));
    }
}
