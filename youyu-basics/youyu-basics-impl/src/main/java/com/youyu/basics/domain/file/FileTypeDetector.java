package com.youyu.basics.domain.file;

import com.youyu.basics.api.constant.BasicsI18nKey;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 文件类型判定：扩展名 → MIME 映射 + 文件头（magic number）校验。
 * <p>
 * 只回答两个问题：
 * <ol>
 *   <li>这个扩展名允许上传吗？允许的话唯一确定的 Content-Type 是什么（客户端不能改写）；</li>
 *   <li>字节内容与声明的扩展名一致吗（防止把 html / 脚本改扩展名传上来）。</li>
 * </ol>
 * <p>
 * 纯函数、无状态、无 Spring 依赖，便于单测与在存储实现侧复用。
 * 规则只覆盖白名单内的类型；新增类型时同时补 {@link #CONTENT_TYPES} 与 {@link #MAGIC_NUMBERS}。
 */
public final class FileTypeDetector {

    /** 扩展名 → MIME（一个扩展名只对应一个 MIME，避免客户端伪造 Content-Type） */
    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("bmp", "image/bmp"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("csv", "text/csv"),
            Map.entry("txt", "text/plain"),
            Map.entry("md", "text/markdown"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("zip", "application/zip"),
            Map.entry("mp4", "video/mp4"));

    /** 文件头魔数：按扩展名分组，命中任意一个即通过 */
    private static final Map<String, byte[][]> MAGIC_NUMBERS = Map.ofEntries(
            Map.entry("jpg", new byte[][]{{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}}),
            Map.entry("jpeg", new byte[][]{{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}}),
            Map.entry("png", new byte[][]{{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}}),
            Map.entry("gif", new byte[][]{{'G', 'I', 'F', '8'}}),
            Map.entry("webp", new byte[][]{{'R', 'I', 'F', 'F'}}),
            Map.entry("bmp", new byte[][]{{'B', 'M'}}),
            Map.entry("pdf", new byte[][]{{'%', 'P', 'D', 'F'}}),
            Map.entry("zip", new byte[][]{{'P', 'K', 0x03, 0x04}, {'P', 'K', 0x05, 0x06}}),
            Map.entry("xlsx", new byte[][]{{'P', 'K', 0x03, 0x04}, {'P', 'K', 0x05, 0x06}}),
            Map.entry("docx", new byte[][]{{'P', 'K', 0x03, 0x04}, {'P', 'K', 0x05, 0x06}}),
            Map.entry("xls", new byte[][]{{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                    (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1}}),
            Map.entry("doc", new byte[][]{{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                    (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1}}));

    /** mp4 的 ftyp 在偏移 4~8 */
    private static final int MP4_FTYP_OFFSET = 4;

    /** 文本类无固定魔数，改为拒绝可执行/可渲染标记 */
    private static final Set<String> TEXT_EXTENSIONS = Set.of("csv", "txt", "md");

    private static final String[] TEXT_DENY_TOKENS = {"<?php", "<script", "<%", "<html", "<body", "<iframe"};

    /** 校验时读取的头部长度 */
    public static final int HEAD_BYTES = 8 * 1024;

    private FileTypeDetector() {
    }

    /**
     * 扩展名对应的 MIME；不支持时返回 {@code null}。
     */
    public static String contentTypeOf(String extension) {
        String ext = normalize(extension);
        return ext == null ? null : CONTENT_TYPES.get(ext);
    }

    /**
     * 校验字节内容与扩展名是否匹配。
     *
     * @param extension 小写扩展名（不含点）
     * @param head      文件头字节（建议前 8KB）
     * @throws com.youyu.common.exception.BusinessFaultException 类型不匹配
     */
    public static void validate(String extension, byte[] head) {
        String ext = normalize(extension);
        AssertBusiness.assertTrue(ext != null && CONTENT_TYPES.containsKey(ext), BasicsI18nKey.FILE_TYPE_UNSUPPORTED,  extension);
        AssertBusiness.assertTrue(head != null && head.length != 0, BasicsI18nKey.FILE_CONTENT_EMPTY);
        if (TEXT_EXTENSIONS.contains(ext)) {
            validateText(ext, head);
            return;
        }
        if ("mp4".equals(ext)) {
            if (!matchesMp4(head)) {
                throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_TYPE_MISMATCH,  ext);
            }
            return;
        }
        byte[][] magics = MAGIC_NUMBERS.get(ext);
        if (magics == null) {
            return;
        }
        for (byte[] magic : magics) {
            if (startsWith(head, magic)) {
                return;
            }
        }
        throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_TYPE_MISMATCH,  ext);
    }

    /**
     * 文本类：不含可被浏览器/容器执行的标记即可。
     * <p>
     * 不做完整 HTML 解析——上传的内容最终以 {@code attachment} 下载，
     * 这里只兜底拦截明显的「改扩展名传脚本」。
     */
    private static void validateText(String ext, byte[] head) {
        String text = new String(head, java.nio.charset.StandardCharsets.ISO_8859_1)
                .toLowerCase(Locale.ROOT);
        for (String token : TEXT_DENY_TOKENS) {
            if (text.contains(token)) {
                throw BusinessFaultException.of(BasicsI18nKey.FILE_CONTENT_UNSAFE,  ext);
            }
        }
    }

    private static boolean matchesMp4(byte[] head) {
        if (head.length < MP4_FTYP_OFFSET + 4) {
            return false;
        }
        return head[MP4_FTYP_OFFSET] == 'f' && head[MP4_FTYP_OFFSET + 1] == 't'
                && head[MP4_FTYP_OFFSET + 2] == 'y' && head[MP4_FTYP_OFFSET + 3] == 'p';
    }

    private static boolean startsWith(byte[] head, byte[] magic) {
        if (head.length < magic.length) {
            return false;
        }
        return Arrays.equals(head, 0, magic.length, magic, 0, magic.length);
    }

    /**
     * 规范化扩展名：去点、去空白、转小写；空返回 {@code null}。
     */
    public static String normalize(String extension) {
        if (extension == null) {
            return null;
        }
        String ext = extension.trim().toLowerCase(Locale.ROOT);
        if (ext.startsWith(".")) {
            ext = ext.substring(1);
        }
        return ext.isEmpty() ? null : ext;
    }
}
