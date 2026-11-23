package com.youyu.common.util;

import java.util.regex.Pattern;

/**
 * 敏感数据脱敏工具类
 * <p>
 * 用于日志输出前对手机号、身份证、密码、Token、银行卡等敏感信息脱敏，
 * 防止敏感数据泄漏到日志文件。配合请求日志（{@code GlobalLogFilter}）与业务日志使用。
 * <p>
 * 性能说明：本类方法均为纯字符串/正则操作，无可避免的 CPU 开销，
 * 建议通过开关（如 {@code logging.request.mask-enabled}）在测试环境关闭。
 *
 * @author demo
 */
public final class SensitiveDataUtil {

    private SensitiveDataUtil() {
    }

    /** 手机号：138****5678 */
    private static final Pattern PHONE = Pattern.compile("(\\d{3})\\d{4}(\\d{4})");

    /** 身份证：前3后4，中间打码 */
    private static final Pattern ID_CARD = Pattern.compile("(\\d{3})\\d{11}(\\d{4})");

    /** 银行卡：保留前4后4 */
    private static final Pattern BANK_CARD = Pattern.compile("(\\d{4})\\d{8,15}(\\d{4})");

    /** 邮箱：保留首字符和 @ 后域名 */
    private static final Pattern EMAIL = Pattern.compile("(\\w)[^@]*(@.*)");

    /**
     * 手机号脱敏：138****5678
     */
    public static String phone(String phone) {
        return mask(phone, PHONE, "$1****$2");
    }

    /**
     * 身份证脱敏：保留前3后4
     */
    public static String idCard(String idCard) {
        return mask(idCard, ID_CARD, "$1***********$2");
    }

    /**
     * 银行卡脱敏：保留前4后4
     */
    public static String bankCard(String cardNo) {
        return mask(cardNo, BANK_CARD, "$1********$2");
    }

    /**
     * 邮箱脱敏：a***@example.com
     */
    public static String email(String email) {
        return mask(email, EMAIL, "$1***$2");
    }

    /**
     * 通用打码：保留首尾各 {@code keepHead}/{@code keepTail} 个字符，中间用 {@code *} 填充。
     * 长度不足时全量打码。
     */
    public static String mask(String value, int keepHead, int keepTail) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        int len = value.length();
        if (len <= keepHead + keepTail) {
            return "*".repeat(len);
        }
        return value.substring(0, keepHead)
                + "*".repeat(len - keepHead - keepTail)
                + value.substring(len - keepTail);
    }

    /**
     * 密码/token 类：完全打码，不保留任何原字符
     */
    public static String secret(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return "******";
    }

    private static String mask(String value, Pattern pattern, String replacement) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return pattern.matcher(value).replaceAll(replacement);
    }
}
