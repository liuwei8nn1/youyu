package com.youyu.basics.interfaces.file.internal;

import java.io.IOException;

import com.youyu.basics.api.file.FileServiceApi;
import com.youyu.basics.api.file.dto.FileUploadDataRequest;
import com.youyu.basics.api.file.dto.FileUploadRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.application.file.FileApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件服务 REST 接口
 * <p>
 * <b>不要加 {@code @Permission}</b>：本类是 {@code FileFeignClient} 的 Feign 入口，
 * {@code /upload-bytes} 还由异步导出线程调用，那条链路没有登录上下文。
 * 隔离靠网关不路由 {@code /internal/**}。
 */
@RestController
@RequestMapping("/internal/file")
@RequiredArgsConstructor
public class InternalFileController implements FileServiceApi {

    private final FileApplicationService fileApplicationService;

    @Override
    @PostMapping("/upload")
    public FileUploadResponse uploadFile(@RequestBody FileUploadRequest request) {
        return new FileUploadResponse();
    }

    /**
     * 上传文件内容（JSON 携带 byte[]，供 Feign 调用）。
     */
    @Override
    @PostMapping("/upload-data")
    public FileUploadResponse uploadData(@RequestBody FileUploadDataRequest request) {
        return fileApplicationService.uploadData(request);
    }

    /**
     * 上传文件内容（multipart 流式）。
     * <p>
     * 供导出等场景上传文件字节：{@code POST /internal/file/upload-bytes}，
     * 以 {@code multipart/form-data} 携带 {@code file} 与元数据字段。
     *
     * @param file         文件内容
     * @param businessType 业务类型
     * @return 上传结果（含 fileId / fileUrl）
     */
    @PostMapping(value = "/upload-bytes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FileUploadResponse uploadBytes(@RequestPart("file") MultipartFile file,
                                          @RequestParam(value = "businessType", required = false) String businessType,
                                          @RequestParam(value = "fileName", required = false) String fileName,
                                          @RequestParam(value = "contentType", required = false) String contentType) {
        FileUploadRequest request = new FileUploadRequest();
        request.setFileName(fileName != null && !fileName.isBlank() ? fileName : file.getOriginalFilename());
        request.setFileSize(file.getSize());
        request.setContentType(contentType != null ? contentType : file.getContentType());
        request.setBusinessType(businessType);
        try {
            return fileApplicationService.uploadFile(request, file.getInputStream(), file.getSize());
        } catch (IOException e) {
            throw new IllegalStateException("读取上传文件失败: " + e.getMessage(), e);
        }
    }

    @Override
    @DeleteMapping("/delete")
    public void deleteFile(@RequestParam("fileId") String fileId) {
        fileApplicationService.deleteFile(fileId);
    }

    @Override
    @GetMapping("/detail")
    public FileUploadResponse getFile(@RequestParam("fileId") String fileId) {
        return fileApplicationService.getFile(fileId);
    }
}