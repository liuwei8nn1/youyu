package com.youyu.basics.application.file.dto;

import java.io.IOException;
import java.io.InputStream;

/**
 * 下载句柄：元信息 + 内容流。
 * <p>
 * 由应用层返回给 Controller，Controller 负责流式写出并关闭；
 * 用独立类型而不是把 {@code Path}/{@code InputStream} 直接抛给接口层，
 * 是为了让「本地读文件」与「对象存储 GET」在接口层看起来完全一致。
 *
 * @param fileName    原始文件名
 * @param contentType MIME 类型
 * @param size        字节数
 * @param stream      内容流（调用方负责关闭）
 */
public record FileDownload(String fileName, String contentType, long size, InputStream stream)
        implements AutoCloseable {

    @Override
    public void close() throws IOException {
        stream.close();
    }
}
