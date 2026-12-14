package com.youyu.common.i18n;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ClientFaultException;
import org.jspecify.annotations.Nullable;
import com.youyu.common.i18n.AssertParam;

/**
 * 入参断言：校验「调用方给的参数是否合法」，失败抛 {@link ClientFaultException}。
 * <p>
 * <b>只传 i18n key，不传已解析文案</b>。{@code assertTrue(cond, I18N.msg(key))} 这种写法是上一版的坑：
 * 传进来的已经是译文，断言里再 {@code I18N.msg(msgCode)} 就变成「拿中文当 key 查一次字典」，
 * 多一次查找、多一条「文案缺失」误报，还让日志里的文案跟着当前线程的 Locale 变。
 * <p>
 * 协议：全局处理器把 {@link ClientFaultException}（{@code Fault.CLIENT}）映射为 <b>HTTP 400</b>，
 * 与 Spring 自身的绑定类 400（{@code @Valid} 失败 / 缺参 / 类型不匹配 / 请求体解析失败）同一口径 ——
 * 4xx 面板 = 契约违约率，只有一个来源，不需要两个面板相加。
 * <p>
 * 与 {@link AssertBusiness} 的分工：
 * <ul>
 *   <li>{@code AssertParam} —— 调用方传错了（前端 bug、爬虫乱打、畸形请求）→ 4xx</li>
 *   <li>{@code AssertBusiness} —— 服务端状态不满足（库存不足、状态不允许）→ 200 + 业务码</li>
 * </ul>
 * 断言条件一律是<b>「通过」的谓词</b>：成立 = 校验通过继续走，不成立才抛。
 * <p>
 * 刻意<b>不</b>提供 {@code Supplier<String>} 重载：那条通道传的是本地拼的调试文案，与「参数是 key」
 * 的模型冲突，调用点已收敛到 {@code IllegalArgumentException}（编程错误 → 500）。
 */
public final class AssertParam {

    private AssertParam() {
    }

    public static void assertTrue(boolean result) {
        if (!result) {
            throw ClientFaultException.of(BaseI18nKey.COMMON_INVALID_PARAM);
        }
    }

    public static void assertTrue(boolean result, String msgKey) {
        if (!result) {
            throw ClientFaultException.of(msgKey);
        }
    }

    public static void assertTrue(boolean result, String msgKey, Object arg) {
        if (!result) {
            throw ClientFaultException.of(msgKey, arg);
        }
    }

    public static void assertTrue(boolean result, String msgKey, Object... args) {
        if (!result) {
            throw ClientFaultException.of(msgKey, args);
        }
    }

    public static void assertFalse(boolean result) {
        assertTrue(!result);
    }

    public static void assertFalse(boolean result, String msgKey) {
        assertTrue(!result, msgKey);
    }

    public static void assertFalse(boolean result, String msgKey, Object arg) {
        assertTrue(!result, msgKey, arg);
    }

    public static void assertFalse(boolean result, String msgKey, Object... args) {
        assertTrue(!result, msgKey, args);
    }

    /** 无消息断言：失败抛通用参数错误；原样返回 obj，可链式使用 */
    public static <T> T assertNotNull(@Nullable T obj) {
        return assertNotNull(obj, BaseI18nKey.COMMON_INVALID_PARAM);
    }

    /** 断言通过时原样返回 obj，方便链式使用：{@code var user = AssertParam.assertNotNull(repo.find(id), key);} */
    public static <T> T assertNotNull(@Nullable T obj, String msgKey) {
        if (obj == null) {
            throw ClientFaultException.of(msgKey);
        }
        return obj;
    }

    public static <T> T assertNotNull(@Nullable T obj, String msgKey, Object arg) {
        if (obj == null) {
            throw ClientFaultException.of(msgKey, arg);
        }
        return obj;
    }

    public static <T> T assertNotNull(@Nullable T obj, String msgKey, Object... args) {
        if (obj == null) {
            throw ClientFaultException.of(msgKey, args);
        }
        return obj;
    }
}
