package com.youyu.framework.export.provider;

/**
 * 导出取数模式。
 * <p>
 * 决定框架如何驱动 {@link ExportDataProvider#fetchNextBatch} 循环取数：
 * <ul>
 *   <li>{@link #OFFSET}：默认。框架按 pageNum 从 1 递增调用，业务可用 offset 分页（可酌情用 lastRow 优化）</li>
 *   <li>{@link #CURSOR}：游标。框架不再递增页码（pageNum 恒为 1），只传 lastRow 推进，
 *       业务用 {@code WHERE id > lastId ORDER BY id LIMIT pageSize} 避开深分页</li>
 *   <li>{@link #STREAM}：流式（预留）。业务可改用 MyBatis-Plus 的 Cursor / ResultHandler 真正流式取数，
 *       框架通过 {@link ExportDataProvider#stream} 逐批吐给写入器，连分页都没有</li>
 * </ul>
 */
public enum ExportFetchMode {

    /** 默认：普通 offset 分页（按 pageNum 递增） */
    OFFSET,

    /** 游标：忽略 pageNum，靠 lastRow 定位下一批（业务自行决定是否用游标优化） */
    CURSOR,

    /** 流式（预留）：借助 MyBatis 游标/ResultHandler，真正一次流式取出 */
    STREAM
}