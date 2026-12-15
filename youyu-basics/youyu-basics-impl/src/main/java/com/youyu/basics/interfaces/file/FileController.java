package com.youyu.basics.interfaces.file;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.basics.api.constant.BasicsI18nKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import com.youyu.auth.api.model.Permission;
import com.youyu.basics.api.file.dto.FileConfirmRequest;
import com.youyu.basics.api.file.dto.FilePresignRequest;
import com.youyu.basics.api.file.dto.FilePresignVO;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.api.file.dto.FileUrlBatchRequest;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.basics.api.file.dto.ShortLinkCreateRequest;
import com.youyu.basics.api.file.dto.ShortLinkVO;
import com.youyu.basics.application.file.dto.FileDownload;
import com.youyu.basics.application.file.service.FileApplicationService;
import com.youyu.basics.application.file.service.FileShortLinkApplicationService;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;
import com.youyu.common.i18n.AssertParam;

/**
 * 文件上传/下载 REST 接口。
 * <p>
 * <b>三段式上传</b>：{@code presign} 建会话（落库 PENDING）→ 传字节（本地 POST 中转 / S3 预签名 PUT 直传）→ {@code confirm} 校验发布。
 * 本地与对象存储共用同一套调用顺序，客户端只按 presign 返回的 {@code method / headers / uploadUrl} 发请求。
 * <p>
 * <b>fileId 对外一律是字符串</b>：内部是雪花 BIGINT（19 位），超出 JS 安全整数范围，
 * 直接输出 number 前端会丢精度。本类负责字符串与内部 Long 的边界转换。
 * <p>
 * 路径均单段（网关 {@code Path=/api/basics/**} + {@code StripPrefix=2} 后到达本类），
 * 标识符一律走 query 或请求体。
 * <p>
 * <b>上传与下载都不参与请求体摘要校验</b>：见 {@code RequestDigestFilter} / {@code ApiSignatureFilter}
 * 里 {@code isUploadPath} 与 {@code skipPaths} 的说明。
 */
@Tag(name = "文件服务", description = "文件上传/下载接口")
@RestController
@RequestMapping("/file")
public class FileController {

    @Resource
    private FileApplicationService fileApplicationService;
    @Resource
    private FileShortLinkApplicationService fileShortLinkApplicationService;
    /**
     * 申请上传地址与上传令牌。
     */
    @Operation(summary = "申请上传地址与上传令牌")
    @PostMapping("/presign")
    @Permission(Permission.LOGIN)
    public Result<FilePresignVO> presign(@RequestBody FilePresignRequest request) {
        return Result.success(fileApplicationService.presign(request,
                UserContextHolder.requireUserId(), UserContextHolder.getMerchantId()));
    }

    /**
     * 接收上传字节（本地模式）。
     * <p>
     * 项目 HTTP 方法规范统一为 GET/POST，本地中转上传用 POST 承载字节流；
     * 对象存储模式的直传地址仍由存储方决定（S3 预签名 PUT），与本项目无关。
     * 参数 {@code t} 是 presign 签发的上传令牌，服务端据此定位 PENDING 记录。
     */
    @Operation(summary = "接收上传字节（本地模式）")
    @PostMapping("/put")
    @Permission(Permission.LOGIN)
    public Result<Void> put(@RequestParam("t") String token, HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        long userId = UserContextHolder.requireUserId();
        try {
            fileApplicationService.putToSlot(token, userId, request.getInputStream(), contentLength);
        } catch (IOException e) {
            // 收流失败是 IO 故障（客户端中断 / 磁盘），不是「业务规则不满足」：
            // 走 UncheckedIOException 落 500，别把服务端故障伪装成 200 的业务拒绝
            throw new UncheckedIOException("接收上传内容失败: userId=" + userId, e);
        }
        return Result.success();
    }

    /**
     * 确认上传：服务端校验并发布文件。
     */
    @Operation(summary = "确认上传：服务端校验并发布文件")
    @PostMapping("/confirm")
    @Permission(Permission.LOGIN)
    public Result<FileUploadResponse> confirm(@RequestBody FileConfirmRequest request) {
        return Result.success(fileApplicationService.confirm(request.getToken(),
                UserContextHolder.requireUserId()));
    }

    /**
     * 换取单个文件的访问地址（带有效期令牌）。
     */
    @Operation(summary = "换取单个文件的访问地址（带有效期令牌）")
    @GetMapping("/url")
    @Permission(Permission.LOGIN)
    public Result<FileUrlVO> url(@RequestParam("fileId") String fileId) {
        return Result.success(fileApplicationService.buildUrl(parseFileId(fileId),
                UserContextHolder.requireUserId()));
    }

    /**
     * 批量换取访问地址（列表页/富文本回显）。
     */
    @Operation(summary = "批量换取访问地址（列表页/富文本回显）")
    @PostMapping("/urls")
    @Permission(Permission.LOGIN)
    public Result<List<FileUrlVO>> urls(@RequestBody FileUrlBatchRequest request) {
        List<Long> fileIds = request.getFileIds() == null ? List.of()
                : request.getFileIds().stream().map(FileController::parseFileIdOrNull)
                        .filter(Objects::nonNull).toList();
        return Result.success(fileApplicationService.buildUrls(fileIds,
                UserContextHolder.requireUserId(), request.getTtlSeconds()));
    }

    /**
     * 下载文件。
     * <p>
     * <b>不要求登录，也不参与网关验签</b>：授权完全由 URL 里的下载令牌承担
     * （加密 + 自带有效期，等价于对象存储的预签名 GET）。这样 {@code <img src>}、
     * {@code <a href>} 这类无法附加请求头的场景可以直接引用。
     * <p>
     * 响应强制 {@code attachment} 且 {@code X-Content-Type-Options: nosniff}，
     * 避免上传内容被浏览器当页面渲染（改扩展名传 html/svg 的第二道防线）。
     * <p>
     * <b>支持单段 {@code Range}</b>（206）：{@code <video>}/{@code <audio>} 播放与断点续传
     * 都依赖它，否则 mp4 必须整段下载完才能播、拖动进度直接失效。多段范围按 RFC 7233
     * 允许的方式忽略（回整个文件）。令牌校验在 Range 之前，越权者拿不到任何字节。
     */
    @Operation(summary = "下载文件")
    @GetMapping("/download")
    public void download(@RequestParam("t") String token,
                         @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader,
                         HttpServletResponse response) throws IOException {
        try (FileDownload download = fileApplicationService.download(token)) {
            String contentType = download.contentType() != null
                    ? download.contentType() : MediaType.APPLICATION_OCTET_STREAM_VALUE;
            long total = download.size();

            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment()
                            .filename(download.fileName() == null ? "download" : download.fileName(),
                                    StandardCharsets.UTF_8)
                            .build().toString());
            response.setHeader("X-Content-Type-Options", "nosniff");
            // 显式声明支持按字节范围读取：播放器与下载器据此才会发 Range 请求
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");

            ByteRange range = ByteRange.parse(rangeHeader, total);
            if (range == null) {
                // 无 Range / 语法非法 / 多段 / 长度未知 → 整文件
                if (total > 0) {
                    response.setContentLengthLong(total);
                }
                download.stream().transferTo(response.getOutputStream());
                return;
            }
            if (!range.satisfiable()) {
                // 起点越界：416 + 声明文件实际长度，客户端可据此纠正重试
                response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + total);
                return;
            }
            response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader(HttpHeaders.CONTENT_RANGE,
                    "bytes " + range.start() + "-" + range.end() + "/" + total);
            response.setContentLengthLong(range.length());
            writeRange(download.stream(), response.getOutputStream(), range);
        }
    }

    /**
     * 从流的指定偏移写 {@code length} 字节。
     * <p>
     * 先 {@code skipNBytes} 定位再按块输出：本地实现的 skip 走 channel 定位，
     * 不是真的读一遍丢掉，所以 {@code bytes=90000000-} 这类尾部请求不会把前面 90MB 读进内存。
     */
    private static void writeRange(InputStream stream, OutputStream out, ByteRange range)
            throws IOException {
        if (range.start() > 0) {
            stream.skipNBytes(range.start());
        }
        byte[] buffer = new byte[8192];
        long remaining = range.length();
        while (remaining > 0) {
            int read = stream.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (read < 0) {
                // 文件实际长度小于库里记录的长度：只能提前结束，由 Content-Length 让客户端感知
                break;
            }
            out.write(buffer, 0, read);
            remaining -= read;
        }
    }

    /**
     * 创建文件短链（长期稳定链接）。
     * <p>
     * 返回的 {@code url} 形如 {@code https://api.example.com/f/Ab3xK9mQ2z}，
     * 不带签名、可永久有效，访问时由服务端 302 到短期签名地址；随时可撤销。
     * {@code ttlSeconds} 不传表示永久。
     */
    @Operation(summary = "创建文件短链（长期稳定链接）")
    @PostMapping("/short-link")
    @Permission(Permission.LOGIN)
    public Result<ShortLinkVO> createShortLink(@RequestBody ShortLinkCreateRequest request) {
        return Result.success(fileShortLinkApplicationService.create(request,
                UserContextHolder.requireUserId()));
    }

    /**
     * 撤销短链（逻辑删除，立即失效，仅创建者可操作）。
     */
    @Operation(summary = "撤销短链（逻辑删除，立即失效，仅创建者可操作）")
    @PostMapping("revokeShortLink")
    @Permission(Permission.LOGIN)
    public Result<Boolean> revokeShortLink(@RequestParam("code") String code) {
        return Result.success(fileShortLinkApplicationService.revoke(code,
                UserContextHolder.requireUserId()));
    }

    /**
     * 删除文件（逻辑删除，仅解除引用，<b>不删物理文件</b>）。
     * <p>
     * 只允许删自己的文件。物理文件由清理任务在保留期后回收 —— 多个业务对象可能共享
     * 同一 fileId，立刻删盘会打挂其他引用方。
     * <p>
     * <b>只在确认没有其他业务对象引用时调用</b>：典型场景是「换头像后释放旧图」这类
     * 一对一关系；一对多的附件不要随手删。
     */
    @Operation(summary = "删除文件（逻辑删除，仅解除引用，<b>不删物理文件</b>）")
    @PostMapping
    @Permission(Permission.LOGIN)
    public Result<Void> delete(@RequestParam("fileId") String fileId) {
        fileApplicationService.deleteFile(parseFileId(fileId), UserContextHolder.requireUserId());
        return Result.success();
    }

    /**
     * 解析必填 fileId：非法格式是<b>调用方传参错误</b>（400），不是业务规则拒绝。
     */
    private static Long parseFileId(String fileId) {
        Long parsed = parseFileIdOrNull(fileId);
        AssertParam.assertNotNull(parsed, BasicsI18nKey.FILE_ID_INVALID);
        return parsed;
    }

    /** 解析可选 fileId：非法或为空返回 {@code null}（批量接口容错用）。 */
    private static Long parseFileIdOrNull(String fileId) {
        if (fileId == null || fileId.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(fileId.trim());
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
