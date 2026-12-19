package com.youyu.basics.application.file.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.youyu.basics.api.constant.BasicsErrorCode;
import com.youyu.basics.api.file.dto.DownloadRecordMarkFailRequest;
import com.youyu.basics.api.file.dto.DownloadRecordMarkSuccessRequest;
import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FilePresignRequest;
import com.youyu.basics.api.file.dto.FilePresignVO;
import com.youyu.basics.api.file.dto.FileUploadResponse;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.basics.application.file.converter.FileConverter;
import com.youyu.basics.application.file.dto.FileDownload;
import com.youyu.basics.application.operlog.service.OperLogRecorder;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.FileTokenCodec;
import com.youyu.basics.domain.file.FileTypeDetector;
import com.youyu.basics.domain.file.FileUploadPolicy;
import com.youyu.basics.domain.file.UploadSlot;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 文件应用服务。
 * <p>
 * 对外上传是<b>三段式</b>：{@link #presign} 建槽位并落库 → {@link #putToSlot} 收字节 →
 * {@link #confirm} 校验发布。本地与对象存储共用这套编排，差异全部收敛在 {@link FileStorageGateway} 实现里。
 * <p>
 * <b>槽位在库里，不在令牌里</b>：presign 直接写一条 {@code state=PENDING} 记录，
 * 目标路径、归属、限制、有效期都是表字段。因此：
 * <ul>
 *   <li>上传令牌只需携带 fileId，URL 短且不会随字段增加而膨胀；</li>
 *   <li>PUT/confirm 的授权校验读库（归属 + 状态 + 过期），比"信任令牌"更可控；</li>
 *   <li>能按用户统计 PENDING 数量，从而限制并发槽位、防刷磁盘 —— 无状态令牌做不到。</li>
 * </ul>
 * 代价是多一个清理任务（PENDING 超期记录），而它本来就要做（逻辑删除的物理清理）。
 * <p>
 * 关键约定：PUBLISHED 之后 file 表是<b>不可变资源</b>，业务侧删除只解除引用（逻辑删除），
 * 不删物理文件；物理文件由定时任务在保留期后回收。
 */
@Slf4j
@Service
public class FileApplicationService {

    /** 未指定业务类型时的兜底目录 */
    private static final String DEFAULT_BIZ = "other";

    /** 内部导出产物固定业务类型 */
    private static final String EXPORT_BIZ = "export";

    /** 令牌类型：上传（只带 fileId，不含任何槽位信息） */
    private static final String TOKEN_KIND_UPLOAD = "u";

    /**
     * 业务类型格式：小写字母开头，后接小写字母/数字/下划线/中划线，最长 32。
     * <p>
     * 它同时是存储路径的一级目录，所以不能由客户端随便填：{@code 头像} 这类值经
     * 目录安全化后会变成空串、回退成 {@code export}，素材就悄悄落进了导出目录；
     * 大小写混杂/带点号的值则会造出一堆看起来相同实则不同的目录。
     * 这里显式拒绝，而不是静默改写。
     */
    private static final Pattern BUSINESS_TYPE_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]{0,31}$");

    @Resource
    private FileRepository fileRepository;
    @Resource
    private FileStorageGateway fileStorageGateway;
    @Resource
    private FileUploadPolicy fileUploadPolicy;
    @Resource
    private FileTokenCodec fileTokenCodec;
    @Resource
    private FileUrlService fileUrlService;
    @Resource
    private SnowflakeIdGenerator snowflakeIdGenerator;
    @Resource
    private DownloadRecordApplicationService downloadRecordApplicationService;
    @Resource
    private OperLogRecorder operLogRecorder;
    // ==================== 对外三段式 ====================

    /**
     * 上传预签名：校验扩展名/大小/并发配额，落一条 PENDING 记录并签发上传令牌。
     *
     * @param request    客户端声明（文件名仅用于取扩展名）
     * @param userId     当前用户
     * @param merchantId 当前商户，可为空
     */
    public FilePresignVO presign(FilePresignRequest request, long userId, Long merchantId) {
        String extension = extractExtension(request.getFileName());
        AssertBusiness.assertTrue(extension != null && fileUploadPolicy.allows(extension), BasicsI18nKey.FILE_TYPE_UNSUPPORTED,  request.getFileName());
        String contentType = FileTypeDetector.contentTypeOf(extension);
        AssertBusiness.assertNotNull(contentType, BasicsI18nKey.FILE_TYPE_UNSUPPORTED,  request.getFileName());
        long maxSize = fileUploadPolicy.maxSize();
        Long declaredSize = request.getFileSize();
        if (declaredSize != null && declaredSize > maxSize) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SIZE_EXCEEDED,  maxSize);
        }
        if (declaredSize != null && declaredSize <= 0) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_EMPTY);
        }

        // 参数格式先校验（纯内存判断），再查库做配额 —— 非法入参不该白跑一次 sum/count
        String businessType = StringUtils.hasText(request.getBusinessType())
                ? request.getBusinessType().trim() : DEFAULT_BIZ;
        if (!BUSINESS_TYPE_PATTERN.matcher(businessType).matches()) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_BUSINESS_TYPE_INVALID,  businessType);
        }

        // 并发槽位配额：只算未过期的 PENDING。过期记录即使清理任务还没扫到也不再占配额，
        // 避免清理延迟反过来卡住正常用户。
        long now = nowSeconds();
        long pending = fileRepository.countActivePending(userId, now);
        if (pending >= fileUploadPolicy.maxPendingPerUser()) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_PENDING_LIMIT,  fileUploadPolicy.maxPendingPerUser());
        }

        // 累计容量配额：并发槽位只约束"同时几个未完成的上传"，一个一个地传同样能占满磁盘
        checkCapacity(userId, declaredSize);

        Long fileId = snowflakeIdGenerator.nextId();
        String storagePath = fileStorageGateway.buildStoragePath(fileId, request.getFileName(),
                businessType, userId);

        File file = File.pending(fileId, request.getFileName(), declaredSize, contentType,
                storagePath, userId, merchantId, businessType,
                fileStorageGateway.storageType(), now + fileUploadPolicy.uploadTtlSeconds());
        if (!fileRepository.save(file)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_SESSION_CREATE_FAILED);
        }

        String token = signUploadToken(fileId);
        UploadSlot slot = fileStorageGateway.createUploadSlot(fileId, token);

        FilePresignVO vo = new FilePresignVO();
        vo.setFileId(String.valueOf(fileId));
        vo.setToken(token);
        vo.setUploadUrl(slot.uploadUrl());
        vo.setMethod(slot.method());
        vo.setContentType(contentType);
        vo.setDirect(slot.direct());
        vo.setExpireAt(file.getExpireAt());
        log.info("上传会话已创建: fileId={}, userId={}, biz={}, ext={}, maxSize={}",
                fileId, userId, businessType, extension, maxSize);
        return vo;
    }

    /**
     * 接收上传字节（本地模式；对象存储直连时不经过本方法）。
     * <p>
     * 只校验会话有效性与归属，不做类型判断——类型校验放在 confirm，
     * 那时才能读到文件头。
     */
    public void putToSlot(String token, long userId, InputStream content, long contentLength) {
        Long fileId = decodeUploadToken(token);
        File file = requirePending(fileId, userId);
        try {
            fileStorageGateway.receive(fileId, content, contentLength, fileUploadPolicy.maxSize());
        } catch (IOException e) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_CONTENT_RECEIVE_FAILED,  e.getMessage());
        }
        // 传输窗口与确认窗口分开：PUT 成功后重新计时，慢网把初始 TTL 用完也不影响 confirm
        fileRepository.renewExpire(fileId, nowSeconds() + fileUploadPolicy.confirmTtlSeconds());
    }

    /**
     * 上传确认：校验大小 / 类型 / 文件头，发布文件并落库。
     * <p>
     * 幂等：同一 fileId 已 CONFIRMED 时直接返回已有结果。
     */
    public FileUploadResponse confirm(String token, long userId) {
        Long fileId = decodeUploadToken(token);
        File file = fileRepository.findByIdIncludePending(fileId);
        AssertBusiness.assertNotNullWithCode(file, GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_UPLOAD_SESSION_NOT_FOUND);
        if (!Objects.equals(file.getOwnerUserId(), userId)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_SESSION_FORBIDDEN);
        }
        if (file.isPublished()) {
            return toResponse(file);
        }
        if (file.isExpired(nowSeconds())) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.FILE_UPLOAD_SESSION_EXPIRED);
        }

        long size;
        try {
            size = fileStorageGateway.verifyAndPublish(fileId, file.getStoragePath(),
                    file.getFileName(), fileUploadPolicy.maxSize());
        } catch (RuntimeException e) {
            // 校验/移动失败：临时文件可能残留，统一清掉；记录保持 PENDING 由清理任务回收
            fileStorageGateway.discard(fileId);
            throw e;
        }
        if (!fileRepository.publish(fileId, size)) {
            // 更新失败有两种原因，处理方式相反，不能一律删文件：
            // 1) 并发下另一个请求已发布成功 → 文件是好的，直接返回，删了会打挂对方的结果；
            // 2) 记录被清理任务物理删掉了 → 这次发布无主，删文件避免磁盘泄漏。
            File latest = fileRepository.findByIdIncludePending(fileId);
            if (latest != null && latest.isPublished()) {
                return toResponse(latest);
            }
            fileStorageGateway.delete(file.getStoragePath());
            throw BusinessFaultException.of(BasicsI18nKey.FILE_RECORD_UPDATE_FAILED);
        }
        log.info("文件发布成功: fileId={}, userId={}, size={}, path={}",
                fileId, userId, size, file.getStoragePath());
        return toResponse(fileRepository.findById(fileId));
    }

    // ==================== 访问地址 ====================

    /**
     * 签发单个文件的访问地址（带有效期令牌，可直接用于 {@code <img src>}）。
     * <p>
     * <b>校验归属</b>：fileId 是雪花（可推导出相邻值），若放任任何登录用户凭 fileId 换地址，
     * 等于把「ID 难猜」当作唯一防线。这里显式要求 owner 匹配。
     * 导出产物（owner 为空）不从这里走，统一经下载中心的归属校验。
     */
    public FileUrlVO buildUrl(Long fileId, long userId) {
        File file = requireFile(fileId);
        assertOwned(file, userId);
        return fileUrlService.build(file);
    }

    /**
     * 批量签发访问地址：列表页/富文本回显一次拿多个。
     * <p>
     * 一次查库，按入参顺序返回；不存在或不属于当前用户的 fileId 会被跳过（不报错，便于前端容错）。
     *
     * @param ttlSeconds 自定义有效期（秒），{@code null} 用配置默认值；超过上限直接拒绝
     */
    public List<FileUrlVO> buildUrls(Collection<Long> fileIds, long userId, Long ttlSeconds) {
        // 先校验有效期：fileIds 为空时也要拒绝非法参数，不能因为"没东西可签"就静默放过
        fileUrlService.validateTtl(ttlSeconds);
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        List<Long> distinct = fileIds.stream().filter(Objects::nonNull).distinct().toList();
        List<File> files = fileRepository.findPublishedByIds(distinct);
        Map<Long, File> byId = new LinkedHashMap<>(files.size());
        files.forEach(f -> byId.put(f.getFileId(), f));

        List<File> ordered = new ArrayList<>(distinct.size());
        for (Long fileId : distinct) {
            File file = byId.get(fileId);
            if (file != null && Objects.equals(file.getOwnerUserId(), userId)) {
                ordered.add(file);
            }
        }
        return fileUrlService.buildAll(ordered, ttlSeconds);
    }

    /**
     * 文件信息（凭 fileId 换取带有效期的访问地址）。
     */
    public FileUploadResponse getFile(Long fileId) {
        File file = fileRepository.findById(fileId);
        return file == null ? null : toResponse(file);
    }

    /**
     * 批量签发访问地址（内部接口用，<b>不校验归属</b>）。
     * <p>
     * 与 {@link #buildUrls} 的区别：那条是对外路径，必须校验 owner；这条是服务间调用，
     * 没有登录上下文，调用方（可信服务）自己负责保证 fileId 属于当前用户。
     * <p>
     * 入参用字符串：跨服务传输统一字符串，避免雪花 Long 在 JSON 里丢精度。
     *
     * @param ttlSeconds 自定义有效期（秒），{@code null} 用配置默认值；超过上限直接拒绝
     */
    public List<FileUrlVO> buildUrlsInternal(Collection<String> fileIds, Long ttlSeconds) {
        // 先校验有效期：fileIds 为空时也要拒绝非法参数
        fileUrlService.validateTtl(ttlSeconds);
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = fileIds.stream()
                .map(FileApplicationService::parseLongId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        List<File> files = fileRepository.findPublishedByIds(ids);
        Map<Long, File> byId = new LinkedHashMap<>(files.size());
        files.forEach(f -> byId.put(f.getFileId(), f));

        List<File> ordered = new ArrayList<>(ids.size());
        for (Long id : ids) {
            File file = byId.get(id);
            if (file != null) {
                ordered.add(file);
            }
        }
        return fileUrlService.buildAll(ordered, ttlSeconds);
    }

    /** 宽松解析：非法值返回 {@code null} 由调用方过滤。 */
    private static Long parseLongId(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 文件元信息（内部只读，不校验归属：调用方是可信服务，写入 fileId 前应先调 {@link #filterOwned}）。
     * <p>
     * 只返回 {@code state=PUBLISHED} 的文件；不存在 / 已删除直接抛业务异常。
     */
    public FileMetaVO metaInternal(String fileId) {
        File file = requireFile(parseLongId(fileId));
        FileMetaVO vo = new FileMetaVO();
        vo.setFileId(String.valueOf(file.getFileId()));
        vo.setFileName(file.getFileName());
        vo.setFileSize(file.getFileSize());
        vo.setContentType(file.getContentType());
        vo.setExt(extractExtension(file.getFileName()));
        return vo;
    }

    /**
     * 文件字节内容（内部只读，不校验归属）；只返回 {@code state=PUBLISHED} 且存储文件存在的文件。
     * <p>
     * 体积由调用方按 {@link #metaInternal} 返回的大小先行校验，再调用本方法；10MB 级别的文本
     * 读进内存可接受，超大数据不要走这条通道。
     */
    public byte[] contentInternal(String fileId) {
        File file = requireFile(parseLongId(fileId));
        if (!file.hasStorage()) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_NOT_FOUND);
        }
        try (InputStream stream = fileStorageGateway.openStream(file.getStoragePath())) {
            return stream.readAllBytes();
        } catch (IOException e) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_READ_FAILED, e.getMessage());
        }
    }

    /**
     * 按下载令牌打开文件流（调用方负责关闭）。
     * <p>
     * 令牌是唯一的授权凭证：下载端点本身不校验登录，以便 {@code <img>} 等场景直接引用。
     */
    public FileDownload download(String token) {
        Long fileId = fileUrlService.resolveFileId(token);
        File file = requireFile(fileId);
        if (!file.hasStorage()) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_NOT_FOUND);
        }
        try {
            InputStream stream = fileStorageGateway.openStream(file.getStoragePath());
            return new FileDownload(file.getFileName(), file.getContentType(),
                    file.getFileSize() == null ? 0 : file.getFileSize(), stream);
        } catch (IOException e) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_READ_FAILED,  e.getMessage());
        }
    }

    /**
     * 归属校验：从入参中筛出确实属于 {@code ownerUserId} 的 fileId。
     * <p>
     * <b>业务侧写入任何 fileId 之前都应调用</b>。签名只能证明「请求是你发的」，
     * 证明不了「这个 fileId 是你的」：攻击者用自己合法登录态 + 合法签名，
     * 就能把别人的 fileId 写进自己的业务字段，再通过业务读接口持续拿到别人文件的地址。
     * <p>
     * 判定只看 {@code owner_user_id}：{@code owner} 为空的系统产物（导出报表）
     * <b>永远不通过</b> —— 让无主文件"人人可用"等于把报表公开。这也是为什么
     * {@code ownerUserId} 传 null 会被直接拒绝，而不是当成"跳过校验"。
     *
     * @param fileIds     待校验的文件ID（字符串，兼容雪花精度）
     * @param ownerUserId 期望归属用户，必填
     * @return 属于该用户的 fileId（保持入参顺序、去重；他人的/无主的/不存在的都不返回）
     */
    public List<String> filterOwned(Collection<String> fileIds, Long ownerUserId) {
        AssertBusiness.assertNotNull(ownerUserId, BasicsI18nKey.FILE_OWNER_REQUIRED);
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        Set<Long> candidates = new LinkedHashSet<>();
        for (String raw : fileIds) {
            Long id = parseLongId(raw);
            if (id != null) {
                candidates.add(id);
            }
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        Set<Long> owned = new HashSet<>(fileRepository.findOwnedIds(candidates, ownerUserId));
        List<String> result = new ArrayList<>(owned.size());
        for (Long id : candidates) {
            if (owned.contains(id)) {
                result.add(String.valueOf(id));
            }
        }
        return result;
    }

    // ==================== 删除 ====================

    /**
     * 逻辑删除文件记录（仅解除业务引用，<b>不删物理文件</b>）。
     * <p>
     * 物理文件由定时任务在保留期后回收：多个业务对象可能共享同一 fileId，
     * 立刻删盘会打挂其他引用方。
     * <p>
     * <b>只在确认没有其他业务对象引用时调用</b>。典型场景是「换头像后释放旧图」
     * 这类一对一、旧值确定不再被引用的关系；一对多的附件不要随手删。
     *
     * @param fileId 文件ID
     * @param userId 当前用户，必须与 owner 一致
     */
    public void deleteFile(Long fileId, long userId) {
        File file = requireFile(fileId);
        assertOwned(file, userId);
        fileRepository.delete(fileId);

        JSONObject params = new JSONObject();
        params.put("fileId", String.valueOf(fileId));
        params.put("fileName", file.getFileName());
        params.put("businessType", file.getBusinessType());
        params.put("fileSize", file.getFileSize());
        operLogRecorder.record(OperLogRecorder.MODULE_FILE, "删除文件", params);
        log.info("文件记录已逻辑删除: fileId={}, userId={}", fileId, userId);
    }

    // ==================== 内部：导出产物落库 ====================

    /**
     * 导出产物落库：存文件 → 落 file 表 → 回写下载记录，一次完成。
     * <p>
     * 服务端自己产出文件，无需两段确认，直接以 PUBLISHED 落库。
     * 任一步失败都会删掉已存文件并回写失败原因，避免「文件在但记录没回写」的中间态。
     */
    public FileUploadResponse exportResult(String recordId, String fileName, String contentType,
                                           InputStream content, long size) {
        Long fileId = snowflakeIdGenerator.nextId();
        String resolvedType = StringUtils.hasText(contentType)
                ? contentType : FileTypeDetector.contentTypeOf(extractExtension(fileName));
        FileStorageGateway.StoredFile stored = null;
        try {
            stored = fileStorageGateway.store(fileId, fileName, resolvedType, EXPORT_BIZ, null, size, content);
            File file = File.published(fileId, fileName, size, resolvedType, stored.storagePath(),
                    null, null, EXPORT_BIZ, fileStorageGateway.storageType());
            if (!fileRepository.save(file)) {
                throw BusinessFaultException.of(BasicsI18nKey.FILE_RECORD_SAVE_FAILED);
            }
            downloadRecordApplicationService.markSuccess(
                    DownloadRecordMarkSuccessRequest.of(recordId, String.valueOf(fileId), size));
            log.info("导出产物已落库: recordId={}, fileId={}, size={}", recordId, fileId, size);
            return toResponse(file);
        } catch (IOException | RuntimeException e) {
            if (stored != null) {
                fileStorageGateway.delete(stored.storagePath());
            }
            downloadRecordApplicationService.markFail(
                    DownloadRecordMarkFailRequest.of(recordId, messageOf(e)));
            throw BusinessFaultException.of(BasicsI18nKey.FILE_EXPORT_PERSIST_FAILED,  messageOf(e));
        }
    }

    // ==================== 内部方法 ====================

    private FileUploadResponse toResponse(File file) {
        return FileConverter.toResponse(file, fileUrlService.buildUrl(file));
    }

    private File requireFile(Long fileId) {
        File file = fileRepository.findById(fileId);
        AssertBusiness.assertNotNullWithCode(file, GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_NOT_FOUND);
        return file;
    }

    /**
     * 取一条有效（未过期、未发布）的 PENDING 记录，并校验归属。
     */
    private File requirePending(Long fileId, long userId) {
        File file = fileRepository.findByIdIncludePending(fileId);
        AssertBusiness.assertNotNullWithCode(file, GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_UPLOAD_SESSION_NOT_FOUND);
        if (!Objects.equals(file.getOwnerUserId(), userId)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_UPLOAD_SESSION_FORBIDDEN);
        }
        AssertBusiness.assertTrueWithCode(file.isPending() && !file.isExpired(nowSeconds()), GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.FILE_UPLOAD_SESSION_EXPIRED);
        return file;
    }

    private void assertOwned(File file, long userId) {
        if (!Objects.equals(file.getOwnerUserId(), userId)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_ACCESS_FORBIDDEN);
        }
    }

    // ==================== 令牌 ====================

    /**
     * 上传令牌：只带类型与 fileId。
     * <p>
     * 槽位信息（路径、限制、归属、有效期）都在库里，令牌不再承载 —— 这是它能保持短小、
     * 也不会随字段增加而膨胀的原因。
     */
    private String signUploadToken(Long fileId) {
        JSONObject payload = new JSONObject();
        payload.put("k", TOKEN_KIND_UPLOAD);
        payload.put("f", fileId);
        return fileTokenCodec.sign(payload.toJSONString());
    }

    /**
     * 解析上传令牌，返回 fileId。
     * <p>
     * 归属与有效期<b>不从这里判断</b>：读库校验才是唯一依据，令牌只证明
     * 「这个 fileId 是服务端签发的」，防的是客户端随意构造 fileId 去试探。
     */
    private Long decodeUploadToken(String token) {
        JSONObject payload = JSON.parseObject(fileTokenCodec.verify(token));
        AssertBusiness.assertTrueWithCode(payload != null && TOKEN_KIND_UPLOAD.equals(payload.getString("k")), BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_TYPE_MISMATCH);
        Long fileId = payload.getLong("f");
        AssertBusiness.assertTrueWithCode(fileId != null && fileId > 0, BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_PAYLOAD_INCOMPLETE);
        return fileId;
    }

    // ==================== 工具 ====================

    /**
     * 校验单用户累计容量。
     * <p>
     * {@code declaredSize} 可能为空（客户端没报大小），此时只能拦「已经满额」的情况；
     * 真正的字节数在 confirm 阶段由存储侧实测，那时若已超配额也只会多占一个文件，
     * 下一次 presign 就会被拦住 —— 这部分误差可以接受，不为了精确拦截把文件读两遍。
     */
    private void checkCapacity(long userId, Long declaredSize) {
        long maxTotal = fileUploadPolicy.maxTotalBytesPerUser();
        if (maxTotal <= 0) {
            return;
        }
        long used = fileRepository.sumPublishedBytes(userId);
        if (used >= maxTotal) {
            throw BusinessFaultException.withKey(BasicsErrorCode.FILE_STORAGE_INSUFFICIENT, BasicsI18nKey.FILE_STORAGE_FULL,  formatBytes(used),  formatBytes(maxTotal));
        }
        if (declaredSize != null && used + declaredSize > maxTotal) {
            throw BusinessFaultException.withKey(BasicsErrorCode.FILE_STORAGE_INSUFFICIENT, BasicsI18nKey.FILE_STORAGE_INSUFFICIENT,  formatBytes(used),  formatBytes(declaredSize),  formatBytes(maxTotal));
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) {
            return String.format("%.1fGB", bytes / 1024.0 / 1024 / 1024);
        }
        if (bytes >= 1024L * 1024) {
            return String.format("%.1fMB", bytes / 1024.0 / 1024);
        }
        if (bytes >= 1024) {
            return String.format("%.1fKB", bytes / 1024.0);
        }
        return bytes + "B";
    }

    private long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }

    /**
     * 从文件名提取扩展名（小写、不含点）；无扩展名返回 {@code null}。
     */
    private String extractExtension(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return null;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return null;
        }
        return FileTypeDetector.normalize(fileName.substring(dot));
    }

    private String messageOf(Exception e) {
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }
}
