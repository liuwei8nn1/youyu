package com.youyu.framework.export.interceptor;

import com.youyu.framework.export.annotation.ExportFormat;
import lombok.Getter;
import lombok.Setter;

/**
 * 一次导出请求的意图信息（由 {@link ExportInterceptor} 在 preHandle 阶段从请求参数解析出来）。
 */
@Getter
public class ExportRequestInfo {

    /** 是否导出请求 */
    private final boolean export;

    /** 是否异步导出 */
    private final boolean async;

    /** 导出格式（请求可通过 exportFormat 指定，否则以 @Export 注解为准） */
    @Setter
    private volatile ExportFormat format;

    public ExportRequestInfo(boolean export, boolean async) {
        this.export = export;
        this.async = async;
    }

}
