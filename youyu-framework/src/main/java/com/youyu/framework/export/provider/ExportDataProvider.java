package com.youyu.framework.export.provider;

import java.util.List;
import java.util.function.Consumer;

import com.youyu.framework.datasource.mybatis.Page;

/**
 * 导出数据源（取数 Provider）。
 * <p>
 * 业务在导出请求下调用 {@link com.youyu.framework.export.interceptor.ExportContextHolder#setProvider}
 * 登记本数据源后，框架代管整个取数流程：
 * <ol>
 *   <li>先 {@link #count()} 取总数，与导出上限比对（超限直接报错）</li>
 *   <li>再按 {@link #fetchMode()} 驱动 {@link #fetchNextBatch} 分批取数（或 {@link #stream} 流式），
 *       帧写器逐批写入，内存占用恒定</li>
 * </ol>
 * <p>
 * 若业务不登记 provider，导出请求会退化为"全量查询"（向后兼容）。
 * <p>
 * 分页/游标语义完全由业务掌控：框架把"页码、每页条数、上一批最后一条"都交给业务，
 * 业务自行决定用 offset 深分页还是用 lastRow 做游标优化，从而绕开"深分页无法统一"的问题。
 *
 * @param <T> 导出的数据行类型（领域对象或 DTO）
 */
public interface ExportDataProvider<T> {

    /**
     * {@code count(*)} 快速取总数，用于导出上限判断。
     */
    long count();

    /**
     * 取数模式。默认 {@link ExportFetchMode#OFFSET}，游标/流式由实现方显式声明。
     */
    default ExportFetchMode fetchMode() {
        return ExportFetchMode.OFFSET;
    }

    /**
     * 取下一批数据（OFFSET / CURSOR 共用）。
     *
     * @param pageNum  当前页码（从 1 开始；CURSOR 模式下恒为 1，请忽略并用 lastRow 定位）
     * @param pageSize 每页条数（由 {@code youyu.export.batch-size} 注入）
     * @param lastRow  上一批的最后一条（首批为 null）。
     *                 业务可用其稳定字段（如主键 id）实现游标，也可忽略走 offset 分页
     * @return 分页结果（records 为本批数据；为空即视为取完）
     */
    Page<T> fetchNextBatch(long pageNum, int pageSize, T lastRow);

    /**
     * 流式取数（STREAM 模式，可选预留）。
     * <p>
     * 实现方借助 MyBatis-Plus {@code Cursor<T>} / {@code ResultHandler}逐条读取，
     * 按 pageSize 攒批后回调 {@code batchConsumer}；框架把每批交给写入器。
     * 未实现时可抛 {@link UnsupportedOperationException}。
     */
    default void stream(Consumer<List<T>> batchConsumer, int pageSize) {
        throw new UnsupportedOperationException("该 provider 未实现流式取数");
    }
}