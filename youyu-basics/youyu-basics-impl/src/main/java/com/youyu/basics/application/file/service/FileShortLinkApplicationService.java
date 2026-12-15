package com.youyu.basics.application.file.service;

import com.youyu.basics.api.constant.BasicsErrorCode;
import com.youyu.common.exception.GenericErrorCode;

import com.youyu.basics.api.constant.BasicsI18nKey;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import com.youyu.basics.api.file.dto.ShortLinkCreateRequest;
import com.youyu.basics.api.file.dto.ShortLinkVO;
import com.youyu.basics.application.operlog.service.OperLogRecorder;
import com.youyu.basics.domain.file.ShortLinkPolicy;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.model.FileShortLink;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.basics.domain.file.repository.FileShortLinkRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 文件短链应用服务。
 * <p>
 * <b>为什么需要短链</b>：S3 的 presigned URL 硬上限 7 天，本地下载令牌也不适合签发长期地址
 * （无状态、签发后不可吊销）。而真实场景（邮件、二维码、外部系统引用）需要「长期可用」。
 * 短链把两件事拆开：
 * <ul>
 *   <li>对外链接 {@code /f/{code}} <b>可以永久有效</b>；</li>
 *   <li>每次访问才 302 到 {@code redirect-ttl-seconds} 内有效的签名地址；</li>
 *   <li>撤销立即生效，访问计数可审计。</li>
 * </ul>
 * 这样本地存储和 S3 行为完全一致 —— 换存储不影响已发出的短链。
 */
@Slf4j
@Service
public class FileShortLinkApplicationService {

    /** Base62 字符表：数字 + 大写 + 小写，URL 安全无需转义 */
    private static final char[] BASE62 =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();

    /** 短码冲突（唯一索引）时的重试次数 */
    private static final int MAX_CODE_RETRY = 5;

    private static final SecureRandom RANDOM = new SecureRandom();

    @Resource
    private FileShortLinkRepository fileShortLinkRepository;
    @Resource
    private FileRepository fileRepository;
    @Resource
    private FileUrlService fileUrlService;
    @Resource
    private ShortLinkPolicy shortLinkPolicy;
    @Resource
    private OperLogRecorder operLogRecorder;
    /**
     * 创建短链。
     * <p>
     * <b>校验归属</b>：只能给自己的文件建短链，否则等于把别人的文件变成公开链接。
     *
     * @param ttlSeconds 短链有效期，{@code null} 表示永久
     */
    public ShortLinkVO create(ShortLinkCreateRequest request, long userId) {
        Long fileId = parseFileId(request.getFileId());
        File file = fileRepository.findById(fileId);
        AssertBusiness.assertNotNullWithCode(file, GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_NOT_FOUND);
        if (!Objects.equals(file.getOwnerUserId(), userId)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_ACCESS_FORBIDDEN);
        }

        Long expireAt = resolveExpireAt(request.getTtlSeconds());

        FileShortLink link = FileShortLink.create(randomCode(), fileId, userId, expireAt, request.getRemark());
        for (int attempt = 1; attempt <= MAX_CODE_RETRY; attempt++) {
            try {
                fileShortLinkRepository.save(link);
                // 短链是「对外公开且可撤销」的链接，谁在什么时候给哪个文件发了链接必须可查
                audit("创建文件短链", link, fileId, request.getRemark());
                return toVO(link);
            } catch (DuplicateKeyException e) {
                // 10 位 Base62 空间约 8.4e17，正常不会撞；撞了就换一个码重试
                log.warn("短码冲突，重新生成: code={}, attempt={}", link.getCode(), attempt);
                link.regenerateCode(randomCode());
            }
        }
        throw BusinessFaultException.of(BasicsI18nKey.FILE_SHORTLINK_CREATE_FAILED);
    }

    /**
     * 撤销短链（逻辑删除，立即失效）。
     * <p>
     * 只有创建者能撤销；已经撤销的再撤销返回 {@code false}（幂等）。
     */
    public boolean revoke(String code, long userId) {
        FileShortLink link = fileShortLinkRepository.findByCode(code);
        if (link == null) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_SHORTLINK_NOT_FOUND);
        }
        if (!link.isOwnedBy(userId)) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SHORTLINK_FORBIDDEN);
        }
        boolean revoked = fileShortLinkRepository.revoke(link.getId());
        if (revoked) {
            // 撤销要留痕：链接发出去后谁能访问就不受控了，下线动作必须有记录
            audit("撤销文件短链", link, link.getFileId(), link.getRemark());
        }
        return revoked;
    }

    /**
     * 解析短链并返回 302 目标地址（匿名访问，浏览器直接打开）。
     * <p>
     * 校验顺序：存在 → 未过期 → 文件仍可用；通过后异步累加访问计数，再签发短期地址。
     *
     * @return 可直接用于 {@code Location} 头的地址（本地为带令牌的下载地址，S3 为预签名 GET）
     */
    public String resolveRedirect(String code) {
        FileShortLink link = fileShortLinkRepository.findByCode(code);
        if (link == null) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_SHORTLINK_NOT_FOUND);
        }
        if (link.isExpired(nowSeconds())) {
            throw BusinessFaultException.withKey(BasicsErrorCode.FILE_LINK_EXPIRED, BasicsI18nKey.FILE_SHORTLINK_EXPIRED);
        }
        File file = fileRepository.findById(link.getFileId());
        if (file == null) {
            // 文件被删除后短链必须同步失效，否则会跳到 404
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.FILE_SHORTLINK_NOT_FOUND);
        }
        try {
            fileShortLinkRepository.touch(link.getId());
        } catch (RuntimeException e) {
            // 计数失败不影响跳转：这是统计信息，不该让用户下不了文件
            log.warn("短链访问计数更新失败: code={}", code, e);
        }
        return fileUrlService.buildUrl(file, shortLinkPolicy.redirectTtlSeconds());
    }

    // ==================== 内部方法 ====================

    /**
     * 记录短链审计。审计失败不影响主流程（{@link OperLogRecorder} 内部已兜住）。
     */
    private void audit(String operation, FileShortLink link, Long fileId, String remark) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("code", link.getCode());
        params.put("fileId", fileId == null ? null : String.valueOf(fileId));
        params.put("expireAt", link.getExpireAt());
        params.put("remark", remark);
        operLogRecorder.record(OperLogRecorder.MODULE_FILE, operation, params);
    }

    private ShortLinkVO toVO(FileShortLink link) {
        ShortLinkVO vo = new ShortLinkVO();
        vo.setCode(link.getCode());
        vo.setUrl(shortLinkPolicy.buildUrl(link.getCode()));
        vo.setExpireAt(link.getExpireAt());
        return vo;
    }

    /**
     * 归一化有效期：{@code null} = 永久；非正数或超过上限直接拒绝。
     * <p>
     * 上限只防误传（例如把毫秒当秒），默认 10 年，不构成业务限制。
     */
    private Long resolveExpireAt(Long ttlSeconds) {
        if (ttlSeconds == null) {
            return null;
        }
        if (ttlSeconds <= 0) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SHORTLINK_TTL_POSITIVE);
        }
        long max = shortLinkPolicy.maxTtlSeconds();
        if (max > 0 && ttlSeconds > max) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_SHORTLINK_TTL_EXCEEDED,  max);
        }
        return nowSeconds() + ttlSeconds;
    }

    /**
     * 生成随机短码。
     * <p>
     * 用 {@link SecureRandom} 而不是 `Random`：短码本身就是访问凭证（匿名可访问），
     * 可预测等于可枚举。
     */
    private String randomCode() {
        int length = shortLinkPolicy.codeLength();
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = BASE62[RANDOM.nextInt(BASE62.length)];
        }
        return new String(chars);
    }

    private static Long parseFileId(String fileId) {
        AssertBusiness.assertTrue(fileId != null && !fileId.isBlank(), BasicsI18nKey.FILE_ID_REQUIRED);
        try {
            long value = Long.parseLong(fileId.trim());
            if (value <= 0) {
                throw BusinessFaultException.of(BasicsI18nKey.FILE_ID_INVALID);
            }
            return value;
        } catch (NumberFormatException e) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_ID_INVALID);
        }
    }

    private long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }
}
