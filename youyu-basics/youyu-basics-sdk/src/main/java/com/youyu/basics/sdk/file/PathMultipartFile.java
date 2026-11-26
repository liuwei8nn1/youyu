package com.youyu.basics.sdk.file;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.web.multipart.MultipartFile;

/**
 * 把本地临时文件包装成 {@link MultipartFile}，供 Feign multipart 调用使用。
 * <p>
 * 异步导出框架产出的是 {@link Path}，而 {@code FileFeignClient} 与服务端
 * {@code InternalFileController} 共用同一套签名（{@link MultipartFile}），
 * 这里做一层适配：只持有路径，构造时不读内容。
 * <p>
 * <b>不要误以为这是流式</b>：{@code feign-form-spring} 的
 * {@code SpringSingleMultipartFileWriter} 实际调用的是 {@link #getBytes()}，
 * 也就是整块读进内存后再拼 multipart 请求体。导出文件的大小由导出框架的
 * {@code maxRows} 上限约束，不在本类处理；真正的流式上传需要换编码器。
 * <p>
 * 仅用于「本地已存在、调用期间不会被删除」的临时文件；不做写入、不做缓存。
 */
class PathMultipartFile implements MultipartFile {

    /** form 字段名，与 {@code @RequestPart("file")} 对应。 */
    private static final String FIELD_NAME = "file";

    private final Path path;
    private final String originalFilename;
    private final String contentType;
    private final long size;

    PathMultipartFile(Path path, String originalFilename, String contentType) {
        this.path = path;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.size = sizeOf(path);
    }

    @Override
    public String getName() {
        return FIELD_NAME;
    }

    @Override
    public String getOriginalFilename() {
        return originalFilename;
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isEmpty() {
        return size <= 0;
    }

    @Override
    public long getSize() {
        return size;
    }

    @Override
    public byte[] getBytes() throws IOException {
        return Files.readAllBytes(path);
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return Files.newInputStream(path);
    }

    @Override
    public void transferTo(File dest) throws IOException, IllegalStateException {
        Files.copy(path, dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static long sizeOf(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            throw new IllegalStateException("读取导出临时文件大小失败: " + path, e);
        }
    }
}
