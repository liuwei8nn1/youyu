package com.youyu.basics.application.operlog.export;

import lombok.Data;

/**
 * 操作日志导出行。
 * <p>
 * 字段名与 {@code @Export} 的 {@code value} 一一对应，表头由 i18n 前缀
 * {@code export.operlog.} + 字段名解析。
 */
@Data
public class OperLogExportRow {

    /** 操作发生时间（yyyy-MM-dd HH:mm:ss） */
    private String operTime;

    private String operatorName;

    /** 操作人类型文案：顾客 / 员工 / 未知 */
    private String operatorTypeLabel;

    private String module;

    private String operation;

    private String requestMethod;

    private String requestUri;

    private String ip;

    /** 结果文案：成功 / 失败 */
    private String statusLabel;

    /** 耗时（毫秒） */
    private String costTime;

    private String errorMsg;
}
