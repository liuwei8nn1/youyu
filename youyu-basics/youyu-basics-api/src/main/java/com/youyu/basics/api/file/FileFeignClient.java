package com.youyu.basics.api.file;

import java.io.File;

import com.youyu.basics.api.file.dto.FileUploadDataRequest;
import com.youyu.basics.api.file.dto.FileUploadRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

/**
 * 文件服务 Feign 客户端。
 * <p>
 * <b>multipart 流式上传</b>：{@link #uploadBytes(File, String, String, String)} 走
 * {@code multipart/form-data}，参数声明为 JDK {@link File}，由 Spring Cloud OpenFeign 的
 * {@code SpringEncoder}（其内部委托 {@code feign.form.spring.SpringFormEncoder}）对流式分块读取，
 * 避免大文件整体进内存。
 */
@FeignClient(name = "basics-service", contextId = "fileFeignClient", path = "/internal/file", url = "${service.url.basics-service:}")
public interface FileFeignClient extends FileServiceApi {

    @Override
    @PostMapping("/upload")
    FileUploadResponse uploadFile(@RequestBody FileUploadRequest request);

    @Override
    @PostMapping("/upload-data")
    FileUploadResponse uploadData(@RequestBody FileUploadDataRequest request);

    /**
     * multipart 流式上传（导出等大文件场景）。
     *
     * @param file         文件（JDK {@link File}，编码器流式读取）
     * @param businessType 业务类型
     * @param fileName     文件名（含扩展名）
     * @param contentType  MIME 类型，可为 null
     * @return 上传结果（含 fileId / fileUrl）
     */
    @PostMapping(value = "/upload-bytes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    FileUploadResponse uploadBytes(@RequestPart("file") File file,
                                   @RequestParam(value = "businessType", required = false) String businessType,
                                   @RequestParam(value = "fileName", required = false) String fileName,
                                   @RequestParam(value = "contentType", required = false) String contentType);

    @Override
    @DeleteMapping("/{fileId}")
    void deleteFile(@PathVariable("fileId") String fileId);

    @Override
    @GetMapping("/{fileId}")
    FileUploadResponse getFile(@PathVariable("fileId") String fileId);
}