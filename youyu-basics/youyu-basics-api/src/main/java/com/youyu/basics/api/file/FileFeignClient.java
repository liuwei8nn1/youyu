package com.youyu.basics.api.file;

import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.api.file.dto.FileUrlBatchRequest;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 文件服务内部接口契约（服务端实现 + Feign 客户端共用）。
 * <p>
 * <b>本接口同时是 {@code InternalFileController} 的父接口</b>：
 * 服务端直接 {@code implements FileFeignClient}，因此方法签名由编译期保证一致——
 * 改了接口而没改实现，或两边参数对不上，编译就会失败，不会等到联调才发现。
 * <p>
 * 接口内的 {@link #PATH} 等常量同时用于 {@code @FeignClient(path = ...)} 与
 * Controller 的 {@code @RequestMapping}，路径只有一处定义。
 * <p>
 * 内部文件契约：导出产物落库、批量换取访问地址、归属校验、元信息与内容只读。都是服务间调用，
 * 不是对外上传通道（对外上传走 {@code /file/presign} 三段式）。
 * <p>
 * <b>multipart</b>：参数声明为 {@link MultipartFile}，由 {@code feign-form-spring} 的
 * {@code SpringFormEncoder} 编码；服务端同名类型直接绑定，两侧零转换。
 * <p>
 * 网关不路由 {@code /internal/**}，本接口不参与对外验签链路，也不需要 {@code @Permission}。
 */
@FeignClient(name = "basics-service", contextId = "fileFeignClient", path = FileFeignClient.PATH,
        url = "${service.url.basics-service:}")
public interface FileFeignClient {

    /** 内部文件接口根路径（Feign 与服务端共用，改这里两边同时生效）。 */
    String PATH = "/internal/file";

    /** 导出产物落库。 */
    String PATH_EXPORT_RESULT = "/export-result";

    /** 批量换取访问地址。 */
    String PATH_URLS = "/urls";

    /** 归属校验：返回确实属于指定用户的 fileId。 */
    String PATH_OWNED = "/owned";

    /** 文件元信息（内部只读）：fileName / fileSize / contentType / ext。 */
    String PATH_META = "/meta";

    /** 文件字节内容（内部只读）：仅返回已发布文件。 */
    String PATH_CONTENT = "/content";

    /**
     * 导出产物落库：存储文件 → 落 file 表 → 回写下载记录成功。
     * <p>
     * <b>返回 {@link Result} 而不是裸对象</b>：服务端失败时（校验不过、落库失败）
     * 由 {@code GlobalExceptionHandler} 统一回 {@code Result.error}，成功时回 {@code Result.success}。
     * 如果这里声明成裸 {@link FileUploadResponse}，错误body 会被反序列化成一个字段全为 null 的对象，
     * 调用方拿到 {@code fileId=null} 却以为成功 —— 失败要能看见，不能靠运气。
     *
     * @param file        文件（由调用方包装为 {@link MultipartFile}）
     * @param recordId    下载记录ID
     * @param fileName    文件名（含扩展名）
     * @param contentType MIME 类型，可为 null
     * @return 文件信息（含 fileId 与访问地址），失败时 {@code isSuccess()==false}
     */
    @PostMapping(value = PATH_EXPORT_RESULT, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Result<FileUploadResponse> exportResult(@RequestPart("file") MultipartFile file,
                                            @RequestParam("recordId") String recordId,
                                            @RequestParam("fileName") String fileName,
                                            @RequestParam(value = "contentType", required = false) String contentType);

    /**
     * 批量换取文件访问地址（内部调用）。
     * <p>
     * 供业务服务把存的 fileId 换成可直接给前端/`<img>` 用的地址。
     * <p>
     * <b>不做归属校验</b>：这是「读取」用途，调用方应先用 {@link #owned} 校验过归属。
     * 服务间没有登录上下文，无法代调用方判断谁是谁。
     * <p>
     * 有效期：{@code request.ttlSeconds} 为空时用服务端默认值（默认 1 小时）；
     * 指定时按指定值签发，但不得超过服务端上限（默认 7 天），超过会抛领域异常。
     * 只在「地址要发给外部、需要比默认窗口更长」时才传，页面内展示不要传。
     *
     * @param request fileId 列表 + 可选有效期（{@code ttlSeconds}）
     * @return 按入参顺序返回，不存在或已删除的会被跳过
     */
    @PostMapping(PATH_URLS)
    Result<List<FileUrlVO>> urls(@RequestBody FileUrlBatchRequest request);

    /**
     * 归属校验：从入参中筛出确实属于 {@code ownerUserId} 的 fileId。
     * <p>
     * <b>业务侧写入任何 fileId 之前都应调用</b>。业务表里只存 fileId 时，
     * 「这个文件是不是他的」没人校验，攻击者用自己的合法登录态 + 合法签名就能把
     * 别人的 fileId 写进自己的业务字段，从而通过业务读接口持续拿到别人文件的地址。
     * 签名只证明"请求是你发的"，不证明"这个 fileId 是你的"。
     * <p>
     * 判定规则：{@code state = PUBLISHED} 且 {@code owner_user_id = ownerUserId}。
     * <b>owner 为 null 的文件（导出产物）永远不通过</b> —— 让无主文件"人人可用"
     * 等于把报表公开。
     *
     * @param request fileId 列表 + 期望的归属用户ID（必填）
     * @return 属于该用户的 fileId（按入参顺序，不存在的、他人的、无主的都不返回）
     */
    @PostMapping(PATH_OWNED)
    Result<List<String>> owned(@RequestBody FileOwnershipRequest request);

    /**
     * 文件元信息（内部只读）。
     * <p>
     * 只返回 {@code state=PUBLISHED} 的文件；不存在或已删除返回错误体（{@code isSuccess()==false}）。
     * 调用方写入 fileId 前仍应先调 {@link #owned} 校验归属。
     *
     * @param fileId 文件ID（字符串形式，避免雪花精度丢失）
     */
    @GetMapping(PATH_META)
    Result<FileMetaVO> meta(@RequestParam("fileId") String fileId);

    /**
     * 文件字节内容（内部只读）。
     * <p>
     * 只返回 {@code state=PUBLISHED} 且存储文件存在的文件；文件不存在时由全局异常处理返回统一错误体。
     * 体积由调用方按 {@link #meta} 返回的大小先行校验。
     *
     * @param fileId 文件ID（字符串形式）
     * @return 文件原始字节
     */
    @GetMapping(value = PATH_CONTENT, produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    byte[] content(@RequestParam("fileId") String fileId);
}
