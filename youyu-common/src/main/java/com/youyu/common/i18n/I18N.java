package com.youyu.common.i18n;

import java.util.Locale;
import java.util.function.Supplier;

import com.youyu.common.exception.ErrorMessageException;
import org.jspecify.annotations.NonNull;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * 国际化工具类
 * 使用方式：I18N.msg("message.code")
 * 底层会自动从HTTP请求头 Accept-Language 解析语言
 */
public class I18N {

	public static MessageSource messageSource;

    public static Supplier<Locale> localeSupplier = LocaleContextHolder::getLocale;
	/**
     * 根据消息代码获取国际化消息
     * 自动从HTTP请求头 Accept-Language 解析当前语言
     * 
     * @param code 消息代码，如 "Message.success"
     * @return 国际化后的消息文本
     */
    public static String msg(String code) {
        return msg(code, new Object[]{});
    }

    /**
     * 根据消息代码获取国际化消息（带参数）
     * <p>
     * 自动从HTTP请求头 Accept-Language 解析当前语言。
     * <p>
     * <b>永不抛异常</b>：MessageSource 未初始化（MQ 消费者 / 定时任务 / 单测）或 key 找不到时返回 code 本身。
     * 这里刻意不抛 IllegalStateException —— 调用点大量位于非 Web 线程，抛出去会把「参数错误」变成服务端故障。
     * 需要拿到「key 不存在」这个事实时，用 {@link #msgOrDefault(String, String)} 并比对返回值。
     *
     * @param code 消息代码，如 "user.welcome"
     * @param args 消息参数，用于替换占位符 {0}, {1} 等
     * @return 国际化后的消息文本
     */
    public static String msg(String code, Object... args) {
        if (messageSource == null) {
            return code;
        }

        // 从当前请求上下文获取Locale（基于Accept-Language请求头）
        Locale locale = localeSupplier.get();

        // 获取国际化消息，如果找不到则返回code本身
        try {
            return messageSource.getMessage(code, args, locale);
        } catch (Exception e) {
            // 如果找不到对应的消息，返回code本身
            return code;
        }
    }

    /**
     * 根据消息代码和指定的 Locale 获取国际化消息
     * <p>
     * 找不到对应消息或 MessageSource 未初始化时返回 code 本身
     *
     * @param code   消息代码
     * @param locale 语言区域
     * @return 国际化后的消息文本
     */
    public static String msg(String code, @NonNull Locale locale) {
        if (messageSource == null) {
            return code;
        }
        try {
            return messageSource.getMessage(code, null, code, locale);
        } catch (Exception e) {
            return code;
        }
    }

    /**
     * 根据消息代码获取国际化消息（带默认值）
     * <p>
     * 找不到对应 key 时返回 defaultMessage，用于「文案可有可无」的导出表头、枚举标签等场景。
     * <p>
     * 不叫 msg 是刻意的：`msg(code, Object...)` 与 `msg(code, String)` 并存时，
     * 第二个参数静态类型是 String 的调用会在重载第一阶段就命中后者，
     * 想传的格式化参数会被当成默认文案吞掉（{0} 原样输出，且不报错）。
     *
     * @param code           消息代码
     * @param defaultMessage 默认消息（当找不到对应code时返回）
     * @return 国际化后的消息文本
     */
    public static String msgOrDefault(String code, String defaultMessage) {
        return msgOrDefault(code, null, defaultMessage);
    }

    /**
     * 根据消息代码获取国际化消息（带参数和默认值）
     *
     * @param code           消息代码
     * @param args           消息参数
     * @param defaultMessage 默认消息
     * @return 国际化后的消息文本
     */
    public static String msgOrDefault(String code, Object[] args, String defaultMessage) {
        if (messageSource == null) {
            return defaultMessage;
        }

        Locale locale = localeSupplier.get();
        try {
            return messageSource.getMessage(code, args, defaultMessage, locale);
        } catch (Exception e) {
            return defaultMessage;
        }
    }

    public static void assertTrue(boolean result) {
        if (!result) {
            // 不在这里取国际化文案：msg() 依赖 MessageSource，MQ 消费者 / 定时任务 / 单测里可能未初始化，
            // 会抛 IllegalStateException，把「参数错误」变成服务端故障。空 message 由全局处理器补默认文案。
            throw new IllegalArgumentException();
        }
    }

    public static void assertTrue(boolean result, String msgCode) {
        if (!result) {
            throw new IllegalArgumentException(msg(msgCode));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object... args) {
        if (!result) {
            throw new IllegalArgumentException(msg(msgCode, args));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object arg) {
        if (!result) {
            throw new IllegalArgumentException(msg(msgCode, arg));
        }
    }

    public static void assertNotNull(Object obj) {
        if (obj == null) {
            throw new IllegalArgumentException();
        }
    }

    public static <T> T assertNotNull(T obj, String msgCode) {
        if (obj == null) {
            throw new IllegalArgumentException(msg(msgCode));
        }
        return obj;
    }

    public static <T> T assertNotNull(T obj, String msgCode, Object arg) {
        if (obj == null) {
            throw new IllegalArgumentException(msg(msgCode, arg));
        }
        return obj;
    }

    public static <T> T assertNotNull(T obj, String msgCode, Object... args) {
        if (obj == null) {
            throw new IllegalArgumentException(msg(msgCode, args));
        }
        return obj;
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

    public static void assertTrueNoTrace(boolean result, String msgCode) {
        if (!result) {
            throw new ErrorMessageException(msg(msgCode), false);
        }
    }

    public static void assertTrueNoTrace(boolean result, String msgCode, Object... args) {
        if (!result) {
            throw new ErrorMessageException(msg(msgCode, args), false);
        }
    }

    public static void assertTrueNoTrace(boolean result, Supplier<String> msgCode) {
        if (!result) {
            throw new ErrorMessageException(msgCode.get(), false);
        }
    }

    public static void assertFalseNoTrace(boolean result, String msgCode) {
        if (result) {
            throw new ErrorMessageException(msg(msgCode), false);
        }
    }

    public static void assertFalseNoTrace(boolean result, String msgCode, Object... args) {
        if (result) {
            throw new ErrorMessageException(msg(msgCode, args), false);
        }
    }

}