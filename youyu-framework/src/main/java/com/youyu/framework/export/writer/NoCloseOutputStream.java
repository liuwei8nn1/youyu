package com.youyu.framework.export.writer;

import java.io.IOException;
import java.io.OutputStream;

/**
 * 代理输出流：将 {@code close()} 降级为 {@code flush()}，不向下游透传 close。
 * <p>
 * fesod 在 {@code finish()} 时（CSV 的 CSVPrinter.close / 通用 autoCloseStream）会主动关闭传入的
 * {@link OutputStream}。同步导出时该流是 servlet 响应流，由业务代码关闭会抛
 * {@code AsyncRequestNotUsableException}（响应已被容器接管，不能由业务代码关闭）；
 * 异步导出时真实文件流由外层 try-with-resources 负责关闭。
 * 因此这里只转发 write/flush，吞掉 close。
 */
final class NoCloseOutputStream extends OutputStream {

    private final OutputStream delegate;

    NoCloseOutputStream(OutputStream delegate) {
        this.delegate = delegate;
    }

    @Override
    public void write(int b) throws IOException {
        delegate.write(b);
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
        delegate.write(b, off, len);
    }

    @Override
    public void flush() throws IOException {
        delegate.flush();
    }

    @Override
    public void close() throws IOException {
        // 只 flush、不透传 close（原因见类注释：CSV 的 CSVPrinter 关闭链不受 autoCloseStream 控制）。
        delegate.flush();
    }
}
