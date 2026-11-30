package com.youyu.common.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * User-Agent 轻量解析
 * <p>
 * <b>只用于展示</b>：把 {@code Mozilla/5.0 (Windows NT 10.0; Win64; x64) ... Chrome/131.0.6778.86 ...}
 * 这种人读不了的长串，解析成「Chrome 131」+「Windows 10/11」两列存下来给管理端看。
 * <b>不要拿它判定端类型</b>（H5 / 小程序 / App）—— UA 可伪造、iPad 会伪装成 Mac、
 * 小程序 UA 固定是微信 webview；端类型由客户端上报，见 {@code TerminalType}。
 * <p>
 * 不引第三方解析库：{@code yauaa} 规则包 5MB+、{@code UserAgentUtils} 已停更，
 * 而这里只需要「浏览器品牌 + 主版本」「系统 + 主版本」，几十行正则足够，
 * 解析不出来统一返回「未知」，不返回 null（否则列表里又是一片空白）。
 * <p>
 * 解析顺序有讲究：Edge / Opera / 微信的 UA 里都带 {@code Chrome/}，iOS 上的 Chrome 是
 * {@code CriOS/}、Firefox 是 {@code FxiOS/}，必须先判专用标记再判通用内核。
 */
public final class UserAgentUtil {

    /** 解析不出来时的展示名 */
    public static final String UNKNOWN = "未知";

    /** 与 {@code yy_user_device.os} / {@code browser} 的列宽保持一致，避免写库被截断报错 */
    private static final int MAX_LENGTH = 50;

    /** 微信内置浏览器 */
    private static final Pattern WECHAT = Pattern.compile("MicroMessenger/([\\d.]+)");
    /** 支付宝内置浏览器 */
    private static final Pattern ALIPAY = Pattern.compile("AlipayClient/([\\d.]+)");
    /** Edge（Chromium 用 Edg/，Android 用 EdgA/，iOS 用 EdgiOS/） */
    private static final Pattern EDGE = Pattern.compile("Edg(?:A|iOS)?/([\\d.]+)");
    /** Opera */
    private static final Pattern OPERA = Pattern.compile("(?:OPR|Opera)/([\\d.]+)");
    /** Vivaldi */
    private static final Pattern VIVALDI = Pattern.compile("Vivaldi/([\\d.]+)");
    /** Firefox（iOS 为 FxiOS/） */
    private static final Pattern FIREFOX = Pattern.compile("(?:Firefox|FxiOS)/([\\d.]+)");
    /** Chrome（iOS 为 CriOS/） */
    private static final Pattern CHROME = Pattern.compile("(?:Chrome|CriOS)/([\\d.]+)");
    /** Safari 的版本号在 Version/ 里 */
    private static final Pattern SAFARI_VERSION = Pattern.compile("Version/([\\d.]+)");
    /** 老 IE */
    private static final Pattern IE = Pattern.compile("(?:MSIE |rv:)([\\d.]+)");

    private static final Pattern WINDOWS = Pattern.compile("Windows NT ([\\d.]+)");
    private static final Pattern ANDROID = Pattern.compile("Android\\s*([\\d.]+)");
    private static final Pattern IOS = Pattern.compile("(?:iPhone )?OS (\\d+)[_.](\\d+)");
    private static final Pattern HARMONY = Pattern.compile("(?:HarmonyOS|OpenHarmony)[/ ]?([\\d.]+)?");
    private static final Pattern MAC = Pattern.compile("Mac OS X (\\d+)[_.](\\d+)");
    private static final Pattern CROS = Pattern.compile("CrOS \\w+ ([\\d.]+)");

    private UserAgentUtil() {
    }

    /**
     * 解析结果
     *
     * @param os      操作系统展示名，如 {@code Windows 10/11}、{@code Android 14}、{@code iOS 17.1}
     * @param browser 浏览器展示名，如 {@code Chrome 131}、{@code 微信 8.0}
     */
    public record Client(String os, String browser) {
    }

    /**
     * 解析 UA
     *
     * @param userAgent 原始 UA，可为空
     * @return 浏览器与系统展示名，解析不出的部分为「未知」
     */
    public static Client parse(@Nullable String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return new Client(UNKNOWN, UNKNOWN);
        }
        return new Client(parseOs(userAgent), parseBrowser(userAgent));
    }

    /**
     * 解析浏览器（品牌 + 主版本）
     */
    public static String parseBrowser(@Nullable String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return UNKNOWN;
        }
        // 先判「套壳」浏览器：它们的 UA 里同样带 Chrome/ 或 Safari/
        String wechat = version(WECHAT, userAgent);
        if (wechat != null) {
            return truncate("微信 " + wechat);
        }
        String alipay = version(ALIPAY, userAgent);
        if (alipay != null) {
            return truncate("支付宝 " + alipay);
        }
        String edge = version(EDGE, userAgent);
        if (edge != null) {
            return truncate("Edge " + edge);
        }
        String opera = version(OPERA, userAgent);
        if (opera != null) {
            return truncate("Opera " + opera);
        }
        String vivaldi = version(VIVALDI, userAgent);
        if (vivaldi != null) {
            return truncate("Vivaldi " + vivaldi);
        }
        String firefox = version(FIREFOX, userAgent);
        if (firefox != null) {
            return truncate("Firefox " + firefox);
        }
        String chrome = version(CHROME, userAgent);
        if (chrome != null) {
            return truncate("Chrome " + chrome);
        }
        // Safari 必须同时有 Safari/ 与 Version/，否则是上面那些内核的尾巴
        if (userAgent.contains("Safari/")) {
            String safari = version(SAFARI_VERSION, userAgent);
            return truncate(safari == null ? "Safari" : "Safari " + safari);
        }
        String ie = version(IE, userAgent);
        if (ie != null) {
            return truncate("IE " + ie);
        }
        return UNKNOWN;
    }

    /**
     * 解析操作系统（系统 + 主版本，能拿到次版本时带上）
     */
    public static String parseOs(@Nullable String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return UNKNOWN;
        }
        Matcher windows = WINDOWS.matcher(userAgent);
        if (windows.find()) {
            return truncate(windowsName(windows.group(1)));
        }
        Matcher android = ANDROID.matcher(userAgent);
        if (android.find()) {
            return truncate("Android " + majorMinor(android.group(1)));
        }
        // iOS 要在 macOS 之前判：iPad/iPhone 的 UA 里也含 "like Mac OS X"
        if (userAgent.contains("iPhone") || userAgent.contains("iPad") || userAgent.contains("iPod")) {
            Matcher ios = IOS.matcher(userAgent);
            String name = userAgent.contains("iPad") ? "iPadOS" : "iOS";
            return truncate(ios.find() ? name + " " + ios.group(1) + "." + ios.group(2) : name);
        }
        if (userAgent.contains("HarmonyOS") || userAgent.contains("OpenHarmony")) {
            Matcher harmony = HARMONY.matcher(userAgent);
            String version = harmony.find() ? harmony.group(1) : null;
            return truncate(version == null || version.isBlank() ? "HarmonyOS" : "HarmonyOS " + majorMinor(version));
        }
        Matcher cros = CROS.matcher(userAgent);
        if (cros.find()) {
            return truncate("ChromeOS " + majorMinor(cros.group(1)));
        }
        if (userAgent.contains("CrOS")) {
            return "ChromeOS";
        }
        Matcher mac = MAC.matcher(userAgent);
        if (mac.find()) {
            return truncate("macOS " + mac.group(1) + "." + mac.group(2));
        }
        if (userAgent.contains("Linux")) {
            return "Linux";
        }
        return UNKNOWN;
    }

    /**
     * Windows NT 版本号 → 人话
     * <p>
     * {@code 10.0} 同时对应 Windows 10 与 11，UA 上无法区分（浏览器冻结了主版本号），
     * 所以老实写「10/11」，不要猜。
     */
    private static String windowsName(String ntVersion) {
        return switch (ntVersion) {
            case "10.0" -> "Windows 10/11";
            case "6.3" -> "Windows 8.1";
            case "6.2" -> "Windows 8";
            case "6.1" -> "Windows 7";
            case "6.0" -> "Windows Vista";
            case "5.1", "5.2" -> "Windows XP";
            default -> "Windows";
        };
    }

    /**
     * 取 {@code 131.0.6778.86} 这样的版本号的主版本
     */
    private static String major(String version) {
        int dot = version.indexOf('.');
        return dot > 0 ? version.substring(0, dot) : version;
    }

    /**
     * 取主.次版本（{@code 17_1} 已被调用方转成 {@code 17.1}）
     */
    private static String majorMinor(String version) {
        String[] parts = version.split("[._]");
        if (parts.length >= 2) {
            return parts[0] + "." + parts[1];
        }
        return parts[0];
    }

    private static String version(Pattern pattern, String userAgent) {
        Matcher matcher = pattern.matcher(userAgent);
        if (!matcher.find()) {
            return null;
        }
        return major(matcher.group(1));
    }

    private static String truncate(String value) {
        return value.length() <= MAX_LENGTH ? value : value.substring(0, MAX_LENGTH);
    }
}
