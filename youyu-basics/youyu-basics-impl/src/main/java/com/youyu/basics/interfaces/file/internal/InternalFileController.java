package com.youyu.basics.interfaces.file.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.api.file.dto.FileUrlBatchRequest;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.basics.application.file.service.FileApplicationService;
import com.youyu.common.model.Result;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import jakarta.annotation.Resource;

/**
 * 文件服务内部接口（仅服务间调用）。
 * <p>
 * <b>实现 {@link FileFeignClient} 而不是平行声明</b>：Feign 契约与服务端实现绑定在同一个接口上，
 * 方法签名由编译期保证一致；路径取自接口常量（{@link FileFeignClient#PATH} 等），
 * 改路径只需改接口一处。原先两边各写一份注解，参数类型（{@code File} / {@code MultipartFile}）
 * 和路径都可能悄悄漂移，只有联调时才暴露。
 * <p>
 * <b>不要加 {@code @Permission}</b>：Feign 调用不带登录上下文，加上必然 403。
 * 隔离靠网关不路由 {@code /internal/**}（{@code NotInternal} 谓词 + {@code InternalPathBlockFilter} 兜底）。
 * <p>
 * 内部文件契约：导出产物落库、批量换取访问地址、归属校验、元信息与内容只读。刻意不做成通用文件上传通道：
 * 对外上传走 {@code /file/presign} 三段式，内部通道只服务导出、地址换取与业务服务的只读读取。
 */
@RestController
@RequestMapping(FileFeignClient.PATH)
public class InternalFileController implements FileFeignClient {

    @Resource
    private FileApplicationService fileApplicationService;
    /**
     * 导出产物落库。
     * <p>
     * 返回 {@link Result} 而非裸对象：失败时由全局异常处理回 {@code Result.error}，
     * 两边形状一致，Feign 侧才能把失败当失败看（详见 {@link FileFeignClient#exportResult}）。
     *
     * @param file        文件内容
     * @param recordId    下载记录ID（同一次调用里回写成功状态）
     * @param fileName    文件名（含扩展名）
     * @param contentType MIME，可空
     */
    @Override
    @PostMapping(value = FileFeignClient.PATH_EXPORT_RESULT, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<FileUploadResponse> exportResult(@RequestPart("file") MultipartFile file,
                                                   @RequestParam("recordId") String recordId,
                                                   @RequestParam("fileName") String fileName,
                                                   @RequestParam(value = "contentType", required = false) String contentType) {
        try {
            return Result.success(fileApplicationService.exportResult(recordId, fileName,
                    contentType != null ? contentType : file.getContentType(),
                    file.getInputStream(), file.getSize()));
        } catch (IOException e) {
            // 技术异常：文案只进日志，响应是固定的 500 文案，所以不走 i18n —— 给用户看的文案
            // 一律由 GlobalExceptionHandler 决定，把异常 message 拼给用户反而会漏内部细节。
            // 用 UncheckedIOException 而不是 IllegalStateException：后者表示「对象状态不对」，
            // 这里明确是 IO 失败。
            throw new UncheckedIOException("读取上传文件失败: recordId=" + recordId + ", fileName=" + fileName, e);
        }
    }

    /**
     * 批量换取访问地址（内部）。
     * <p>
     * 业务服务把存的 fileId 换成可用地址时调用。内部接口没有登录上下文，
     * <b>不做归属校验</b>——调用方是可信服务，业务侧必须自己保证 fileId 属于当前用户，
     * 校验用 {@link FileFeignClient#owned}。
     */
    @Override
    @PostMapping(FileFeignClient.PATH_URLS)
    public Result<List<FileUrlVO>> urls(@RequestBody FileUrlBatchRequest request) {
        return Result.success(fileApplicationService.buildUrlsInternal(
                request.getFileIds(), request.getTtlSeconds()));
    }

    /**
     * 归属校验（内部）：返回确实属于指定用户的 fileId。
     * <p>
     * 业务侧写入 fileId 之前调用，防止「把自己的业务字段写成别人的 fileId」
     * 从而借业务读接口拿到别人文件的地址。
     */
    @Override
    @PostMapping(FileFeignClient.PATH_OWNED)
    public Result<List<String>> owned(@RequestBody FileOwnershipRequest request) {
        return Result.success(fileApplicationService.filterOwned(
                request.getFileIds(), request.getOwnerUserId()));
    }

    /**
     * 文件元信息（内部只读）。只返回已发布文件；调用方写入 fileId 前应先调 {@link #owned} 校验归属。
     */
    @Override
    @GetMapping(FileFeignClient.PATH_META)
    public Result<FileMetaVO> meta(@RequestParam("fileId") String fileId) {
        return Result.success(fileApplicationService.metaInternal(fileId));
    }

    /**
     * 文件字节内容（内部只读）。文件不存在时由全局异常处理返回统一错误体。
     */
    @Override
    @GetMapping(value = FileFeignClient.PATH_CONTENT, produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public byte[] content(@RequestParam("fileId") String fileId) {
        return fileApplicationService.contentInternal(fileId);
    }
}
