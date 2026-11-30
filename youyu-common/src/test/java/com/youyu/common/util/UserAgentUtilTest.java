package com.youyu.common.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * {@link UserAgentUtil} 解析测试
 * <p>
 * 用例取自各端真实 UA：这些串的顺序陷阱（Edge / 微信的 UA 里都有 {@code Chrome/}、
 * iOS 的 Chrome 是 {@code CriOS/}、iPad 伪装 Mac）是最容易写错的地方。
 */
public class UserAgentUtilTest {

    /** Windows + Chrome */
    @Test
    public void windowsChrome() {
        String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/131.0.6778.86 Safari/537.36";
        UserAgentUtil.Client client = UserAgentUtil.parse(ua);
        assertEquals("Windows 10/11", client.os());
        assertEquals("Chrome 131", client.browser());
    }

    /** Edge 的 UA 也含 Chrome/，必须先判 Edg/ */
    @Test
    public void edgeBeforeChrome() {
        String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/131.0.0.0 Safari/537.36 Edg/131.0.2903.70";
        assertEquals("Edge 131", UserAgentUtil.parseBrowser(ua));
    }

    /** macOS + Safari（Safari 版本在 Version/ 里） */
    @Test
    public void macSafari() {
        String ua = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                + "Version/17.1 Safari/605.1.15";
        UserAgentUtil.Client client = UserAgentUtil.parse(ua);
        assertEquals("macOS 10.15", client.os());
        assertEquals("Safari 17", client.browser());
    }

    /** iPad 的 UA 含 like Mac OS X，不能被当成 macOS */
    @Test
    public void ipadIsNotMac() {
        String ua = "Mozilla/5.0 (iPad; CPU OS 17_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                + "Version/17.1 Mobile/15E148 Safari/604.1";
        assertEquals("iPadOS 17.1", UserAgentUtil.parseOs(ua));
    }

    /** iPhone + 微信内置浏览器 */
    @Test
    public void iphoneWechat() {
        String ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                + "Mobile/15E148 MicroMessenger/8.0.44(0x18002c2b) NetType/WIFI Language/zh_CN";
        UserAgentUtil.Client client = UserAgentUtil.parse(ua);
        assertEquals("iOS 17.1", client.os());
        assertEquals("微信 8", client.browser());
    }

    /** Android + Chrome，微信优先于 Chrome */
    @Test
    public void androidChrome() {
        String android = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/131.0.6778.86 Mobile Safari/537.36";
        assertEquals("Android 14", UserAgentUtil.parseOs(android));
        assertEquals("Chrome 131", UserAgentUtil.parseBrowser(android));
        assertEquals("微信 8", UserAgentUtil.parseBrowser(android + " MicroMessenger/8.0.44"));
    }

    /** iOS 上的 Chrome 是 CriOS/ */
    @Test
    public void chromeOnIos() {
        String ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) "
                + "CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1";
        assertEquals("Chrome 131", UserAgentUtil.parseBrowser(ua));
    }

    /** 空 UA / 机器人 UA 统一返回「未知」，不返回 null */
    @Test
    public void unknownFallback() {
        assertEquals(UserAgentUtil.UNKNOWN, UserAgentUtil.parse(null).browser());
        assertEquals(UserAgentUtil.UNKNOWN, UserAgentUtil.parse("  ").os());
        assertEquals(UserAgentUtil.UNKNOWN, UserAgentUtil.parseBrowser("curl/8.4.0"));
        assertEquals(UserAgentUtil.UNKNOWN, UserAgentUtil.parseOs("curl/8.4.0"));
    }

    /** 结果长度不超过列宽 50，避免写库被截断 */
    @Test
    public void truncateToColumnWidth() {
        String ugly = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/131.0.6778.86 Safari/537.36 MicroMessenger/8.0.44.0(0x28002c3d) NetType/WIFI";
        assertTrue(UserAgentUtil.parseBrowser(ugly).length() <= 50);
        assertTrue(UserAgentUtil.parseOs(ugly).length() <= 50);
    }
}
