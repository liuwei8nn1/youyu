package com.youyu.basics.application.file.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.youyu.basics.api.constant.BasicsErrorCode;
import com.youyu.basics.api.file.dto.FileUrlVO;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.file.FileStorageGateway;
import com.youyu.basics.domain.file.FileTokenCodec;
import com.youyu.basics.domain.file.FileUploadPolicy;
import com.youyu.basics.domain.file.model.File;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 文件访问地址服务：签发/解析带有效期的下载令牌。
 * <p>
 * 独立成一个服务，是因为<b>上传链路</b>（{@code FileApplicationService}）与
 * <b>下载记录</b>（{@code DownloadRecordApplicationService}）都要生成 URL，
 * 放在任一侧都会形成循环依赖。
 * <p>
 * 下载令牌是<b>无状态</b>的：只含 {@code fileId + 有效期}，加密后直接放 query。
 * 因此 {@code /file/download} 不需要登录、不需要验签——授权完全由令牌承担，
 * 与对象存储的预签名 GET 同级。这样 {@code <img src>} 也能直接引用。
 * <p>
 * <b>下载地址不能做一次性消费</b>：{@code <img>} 会被浏览器重试、被多标签页引用、
 * 被 CDN 预取，一次性会让第二次访问直接 404。这也是下载侧坚持无状态的原因之一
 * （另一个原因是长期有效 URL 若落 Redis 会持续占内存）。
 */
@Slf4j
@Service
public class FileUrlService {

    /** 令牌类型：下载 */
    private static final String TOKEN_KIND_DOWNLOAD = "d";

    @Resource
    private FileStorageGateway fileStorageGateway;
    @Resource
    private FileTokenCodec fileTokenCodec;
    @Resource
    private FileUploadPolicy fileUploadPolicy;
    /**
     * 生成带令牌的访问地址（不含过期时间，内部用；使用配置默认有效期）。
     */
    public String buildUrl(File file) {
        return buildUrl(file, null);
    }

    /**
     * 生成带令牌的访问地址（不含过期时间，内部用）。
     *
     * @param ttlSeconds 自定义有效期（秒），{@code null} 表示用配置默认值
     */
    public String buildUrl(File file, Long ttlSeconds) {
        long ttl = resolveTtl(ttlSeconds);
        long expireAt = nowSeconds() + ttl;
        return fileStorageGateway.buildAccessUrl(file.getFileId(), file.getStoragePath(),
                sign(file.getFileId(), expireAt), ttl);
    }

    /**
     * 生成带令牌的访问地址 + 过期时间（对外用；使用配置默认有效期）。
     */
    public FileUrlVO build(File file) {
        return build(file, null);
    }

    /**
     * 生成带令牌的访问地址 + 过期时间（对外用）。
     *
     * @param ttlSeconds 自定义有效期（秒），{@code null} 表示用配置默认值
     */
    public FileUrlVO build(File file, Long ttlSeconds) {
        return buildWithTtl(file, resolveTtl(ttlSeconds));
    }

    /**
     * 批量生成（按入参顺序，保持与业务列表一致；使用配置默认有效期）。
     */
    public List<FileUrlVO> buildAll(List<File> files) {
        return buildAll(files, null);
    }

    /**
     * 批量生成（按入参顺序，保持与业务列表一致）。
     *
     * @param ttlSeconds 自定义有效期（秒），{@code null} 表示用配置默认值
     */
    public List<FileUrlVO> buildAll(List<File> files, Long ttlSeconds) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        // 先校验一次，避免同一个非法 ttl 在循环里重复抛（也能保证「列表为空时也不静默放过非法参数」）
        long ttl = resolveTtl(ttlSeconds);
        List<FileUrlVO> result = new ArrayList<>(files.size());
        for (File file : files) {
            result.add(buildWithTtl(file, ttl));
        }
        return result;
    }

    /**
     * 解析下载令牌，返回 fileId。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 令牌非法、类型不符或已过期
     */
    public Long resolveFileId(String token) {
        JSONObject payload = JSON.parseObject(fileTokenCodec.verify(token));
        AssertBusiness.assertTrueWithCode(payload != null && TOKEN_KIND_DOWNLOAD.equals(payload.getString("k")), BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_TYPE_MISMATCH);
        long expireAt = payload.getLongValue("x");
        if (expireAt > 0 && expireAt < nowSeconds()) {
            throw BusinessFaultException.withKey(BasicsErrorCode.FILE_LINK_EXPIRED, BasicsI18nKey.FILE_DOWNLOAD_URL_EXPIRED);
        }
        Long fileId = payload.getLong("f");
        AssertBusiness.assertTrueWithCode(fileId != null && fileId > 0, BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_PAYLOAD_INCOMPLETE);
        return fileId;
    }

    /**
     * 校验有效期参数是否合法（幂等，纯计算，不产生副作用）。
     * <p>
     * 供应用层在「查库之前」调用：即使 fileIds 为空、没有文件要签发，
     * 非法参数也不该被静默接受。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 有效期非正数或超过上限
     */
    public void validateTtl(Long ttlSeconds) {
        resolveTtl(ttlSeconds);
    }

    private FileUrlVO buildWithTtl(File file, long ttlSeconds) {
        long expireAt = nowSeconds() + ttlSeconds;
        FileUrlVO vo = new FileUrlVO();
        vo.setFileId(String.valueOf(file.getFileId()));
        vo.setUrl(fileStorageGateway.buildAccessUrl(file.getFileId(), file.getStoragePath(),
                sign(file.getFileId(), expireAt), ttlSeconds));
        vo.setExpireAt(expireAt);
        return vo;
    }

    /**
     * 归一化有效期：未指定用默认值；非法或超过上限直接拒绝。
     * <p>
     * 下载令牌是无状态的、签发后无法吊销，所以窗口不能由调用方无限放大；
     * 上限对应配置 {@code youyu.file.download-url-max-ttl-seconds}。
     */
    private long resolveTtl(Long ttlSeconds) {
        if (ttlSeconds == null) {
            return fileUploadPolicy.downloadUrlTtlSeconds();
        }
        if (ttlSeconds <= 0) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_URL_TTL_POSITIVE);
        }
        long max = fileUploadPolicy.downloadUrlMaxTtlSeconds();
        if (ttlSeconds > max) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_URL_TTL_EXCEEDED,  max);
        }
        return ttlSeconds;
    }

    private String sign(Long fileId, long expireAt) {
        JSONObject payload = new JSONObject();
        payload.put("k", TOKEN_KIND_DOWNLOAD);
        payload.put("f", fileId);
        payload.put("x", expireAt);
        return fileTokenCodec.sign(payload.toJSONString());
    }

    private long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }
}
