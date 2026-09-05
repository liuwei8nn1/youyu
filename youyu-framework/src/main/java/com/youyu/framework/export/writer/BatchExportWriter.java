package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;

import com.youyu.framework.export.annotation.ExportFormat;
import com.youyu.framework.export.context.ExportContext;

/**
 * 支持分批写入的导出器（大数据量流式导出）。
 * <p>
 * 与一次性写入的 {@link ExportWriter} 不同，本接口用于"provider 分批取数"场景：
 * 先 {@link #start} 开启一次导出会话，再反复 {@link Handler#writeBatch} 逐批追加，
 * 最后 {@link Handler#finish} 收尾。内存占用恒定，适配大表导出（同步流式 / 异步写文件均走此接口）。
 * <p>
 * <b>实现契约</b>：实现类是<b>无状态工厂</b>——单例注册进容器、并发复用安全；
 * 每次导出的会话状态（底层 writer、缓冲等）必须由 {@link #start} 返回的 {@link Handler} 独占持有。
 * 昂贵资源（预编译模板、连接池）的复用由实现方在 start 内自行控制。
 */
public interface BatchExportWriter {

    /**
     * 是否支持指定格式。
     */
    boolean supports(ExportFormat format);

    /**
     * 开启一次导出会话（写 BOM / 表头等初始化），返回本次导出独占使用的会话句柄。
     *
     * @param context 导出上下文
     * @param output  目标输出流
     * @return 会话句柄，生命周期由调用方 try-with-resources 界定
     */
    Handler start(ExportContext context, OutputStream output) throws IOException;

    /**
     * 一次导出会话。
     * <p>
     * 生命周期：正常路径 {@link #finish()} 收尾刷写后由 {@link #close()} 兜底释放；
     * 异常路径仅 {@link #close()}（实现必须保证 close 幂等且不抛出异常）。
     */
    interface Handler extends AutoCloseable {

        /**
         * 追加写入一批数据。
         *
         * @param batch 本批数据行
         */
        void writeBatch(Collection<?> batch) throws IOException;

        /**
         * 正常收尾：flush 并写出文件尾。幂等，收尾后不得再 {@link #writeBatch}。
         */
        void finish() throws IOException;

        /**
         * 释放资源。幂等，异常路径下也会被调用，实现不得抛出异常。
         */
        @Override
        void close();
    }
}
