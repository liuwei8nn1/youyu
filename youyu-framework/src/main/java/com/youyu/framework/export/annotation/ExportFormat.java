package com.youyu.framework.export.annotation;

/**
 * 导出文件格式
 * <p>
 * 默认使用 CSV（对大数据量友好，流式导出，内存占用低）；
 * 支持扩展 XLSX 等格式。
 */
public enum ExportFormat {

    /** CSV（默认，大数据量友好） */
    CSV,

    /** Excel 2007+ */
    XLSX;

    /**
     * 获取文件扩展名（不含点）
     */
    public String extension() {
        return name().toLowerCase();
    }
}
