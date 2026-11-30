package com.youyu.basics.domain.file;

import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 存储路径规则：{@code {businessType}/{ownerUserId}/{yyyyMM}/{fileId}{ext}}。
 * <p>
 * 抽成独立工具而不是各实现各写一遍：本地目录与对象存储的 key <b>必须是同一条规则</b>，
 * 否则切换 {@code storage-type} 后，老文件的 {@code storage_path} 在新实现里就找不到对象。
 * <p>
 * 路径由服务端生成（fileId 是雪花、businessType 过白名单正则），本类不接受外部输入拼接，
 * 因此只做「目录段安全化」这一层清洗，用于兜住内部调用方传入的异常值。
 */
public final class StoragePathRules {

    /** 无归属场景（内部导出）的目录名 */
    public static final String EXPORT_BIZ = "export";

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private static final int MAX_SEGMENT_LENGTH = 32;

    private StoragePathRules() {
    }

    /**
     * 计算正式区相对路径。
     *
     * @param ownerUserId 归属用户，{@code null} 表示系统产物（导出），落到 {@code 0}
     */
    public static String build(Long fileId, String fileName, String businessType, Long ownerUserId) {
        String biz = sanitizeSegment(businessType);
        String owner = ownerUserId == null ? "0" : String.valueOf(ownerUserId);
        return biz + "/" + owner + "/" + LocalDate.now().format(MONTH) + "/" + fileId + extensionWithDot(fileName);
    }

    /**
     * 目录段安全化：只保留字母数字、下划线、中划线，最长 32；无有效字符时回退 {@link #EXPORT_BIZ}。
     */
    public static String sanitizeSegment(String value) {
        if (!StringUtils.hasText(value)) {
            return EXPORT_BIZ;
        }
        String safe = value.trim().replaceAll("[^A-Za-z0-9_-]", "");
        if (safe.isEmpty()) {
            return EXPORT_BIZ;
        }
        return safe.length() > MAX_SEGMENT_LENGTH ? safe.substring(0, MAX_SEGMENT_LENGTH) : safe;
    }

    /**
     * 取扩展名（含点、小写）；无扩展名返回空串。
     */
    public static String extensionWithDot(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot).toLowerCase() : "";
    }
}
