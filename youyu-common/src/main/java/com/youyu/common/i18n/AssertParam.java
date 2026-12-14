package com.youyu.common.i18n;

import org.jspecify.annotations.Nullable;

/**
 * 入参断言：校验「调用方给的参数是否合法」，失败抛 {@link IllegalArgumentException}。
 * <p>
 * 全局处理器把这类异常归一化为 <b>HTTP 200 + body code 400</b>（透传 message），并记入 VALIDATION 指标——
 * 语义是「调用方的锅」：前端 bug、爬虫乱打、网关透传畸形请求，都会堆在这条曲线上。
 * <p>
 * 注意区分：{@code @Valid} / 缺参 / 类型不匹配 / 请求体解析失败这些<b>请求绑定</b>失败才是真实 HTTP 400，
 * 它们由 Spring 抛出、与断言无关。
 * <p>
 * 与 {@link AssertBusiness} 的分工：
 * <ul>
 *   <li>{@code AssertParam} —— 参数不合法（信任边界入参校验），HTTP 400</li>
 *   <li>{@code AssertBusiness} —— 业务规则不满足（服务端状态触顶等），HTTP 200 + 业务码</li>
 * </ul>
 * 断言条件一律是<b>「通过」的谓词</b>：条件成立 = 校验通过继续走；不成立才抛。
 * <p>
 * 注意：无消息重载刻意不在断言处取国际化文案——{@code msg()} 依赖 MessageSource，
 * MQ 消费者 / 定时任务 / 单测里可能未初始化，会抛 IllegalStateException，
 * 把「参数错误」变成服务端故障。空 message 由全局处理器补默认文案。
 */
public final class AssertParam {

    private AssertParam() {
    }

    public static void assertTrue(boolean result) {
        if (!result) {
            throw new IllegalArgumentException();
        }
    }

    public static void assertTrue(boolean result, String msgCode) {
        if (!result) {
            throw new IllegalArgumentException(I18N.msg(msgCode));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object arg) {
        if (!result) {
            throw new IllegalArgumentException(I18N.msg(msgCode, arg));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object... args) {
        if (!result) {
            throw new IllegalArgumentException(I18N.msg(msgCode, args));
        }
    }

    public static void assertFalse(boolean result) {
        assertTrue(!result);
    }

    public static void assertFalse(boolean result, String msgCode) {
        assertTrue(!result, msgCode);
    }

    public static void assertFalse(boolean result, String msgCode, Object arg) {
        assertTrue(!result, msgCode, arg);
    }

    public static void assertFalse(boolean result, String msgCode, Object... args) {
        assertTrue(!result, msgCode, args);
    }

    /** 无消息断言：失败抛 IllegalArgumentException；原样返回 obj，可链式使用 */
    public static <T> T assertNotNull(@Nullable T obj) {
        if (obj == null) {
            throw new IllegalArgumentException();
        }
        return obj;
    }

    /** 惰性诊断文案断言：文案是本地拼接的调试信息（非 i18n key），仅在失败时才拼接 */
    public static void assertTrue(boolean result, java.util.function.Supplier<String> msg) {
        if (!result) {
            throw new IllegalArgumentException(msg.get());
        }
    }

    /** 断言通过时原样返回 obj，方便链式使用：{@code var user = AssertParam.assertNotNull(repo.find(id), key);} */
    public static <T> T assertNotNull(@Nullable T obj, String msgCode) {
        if (obj == null) {
            throw new IllegalArgumentException(I18N.msg(msgCode));
        }
        return obj;
    }

    public static <T> T assertNotNull(@Nullable T obj, String msgCode, Object arg) {
        if (obj == null) {
            throw new IllegalArgumentException(I18N.msg(msgCode, arg));
        }
        return obj;
    }

    public static <T> T assertNotNull(@Nullable T obj, String msgCode, Object... args) {
        if (obj == null) {
            throw new IllegalArgumentException(I18N.msg(msgCode, args));
        }
        return obj;
    }
}
