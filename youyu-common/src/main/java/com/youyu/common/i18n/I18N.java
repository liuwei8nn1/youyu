package com.youyu.common.i18n;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * 国际化工具类
 * 使用方式：I18N.msg("message.code")
 * 底层会自动从HTTP请求头 Accept-Language 解析语言
 */
public class I18N {

    private static final Logger log = LoggerFactory.getLogger(I18N.class);

    /**
     * 「查不到」哨兵：绝不会是任何一条真实文案，用来把「命中」和「未命中」区分开。
     * <p>
     * 不用 {@code null} 作默认值：{@code AbstractMessageSource} 在 defaultMessage 为 null 时会回落到
     * {@code getDefaultMessage(code)}，部分实现会返回 code 本身，判定不稳定。哨兵是确定的。
     */
    private static final String MISSING_TEXT = "\u0000youyu.i18n.missing";

    public static MessageSource messageSource;

    public static Supplier<Locale> localeSupplier = LocaleContextHolder::getLocale;

    /** 缺 key 上报钩子：由 framework 的 ApiErrorMetrics 注册，common 不反向依赖监控实现 */
    private static volatile Consumer<String> missingKeyListener = key -> {
    };

    public static void setMissingKeyListener(Consumer<String> listener) {
        if (listener != null) {
            missingKeyListener = listener;
        }
    }

    /**
     * 解析响应文案：<b>异常出口专用的那一次解析</b>。
     * <p>
     * 与 {@link #msg(String, Object...)} 的区别只有一点，但很关键：<b>不靠异常判断未命中</b>。
     * {@code msg(code, args)} 走三参 {@code getMessage(code, args, locale)}，key 缺失时抛
     * {@code NoSuchMessageException} 再被 catch —— 一次失败要构造异常 + 填栈，热路径上代价可观。
     * 这里改走四参加默认值的重载：未命中直接返回哨兵，<b>全链路零异常</b>。
     * <p>
     * 也因此不需要「先判断字符串像不像 key」：调用方（{@code YouyuException} / 断言）已经确定它是 key，
     * 类型上不再有歧义，正则只会白扫一遍字符串。
     * <p>
     * 三种情况：
     * <ul>
     *   <li>命中 → 返回译文；</li>
     *   <li>未命中 → 上报 {@code youyu.i18n.missing{key}} + warn 日志，返回 <b>key 本身</b>。
     *       刻意不降级成「参数无效」这类通用文案：通用文案会让用户看到一条错误提示但内容不对，
     *       比看到 key 更难排查；key 泄露是丑的，但一定被测试和告警抓出来；</li>
     *   <li>MessageSource 未初始化（单测 / 纯 MQ 进程）→ 直接返回 key，不做缺失判定，
     *       避免把「没装容器」误报成「文案漏配」。</li>
     * </ul>
     */
    public static String resolve(String msgKey, Object... args) {
        return resolveInternal(msgKey, localeSupplier.get(), args);
    }

    /**
     * 出口专用解析，显式指定 Locale。
     * <p>
     * 供 WebFlux（网关）这类不自动填充 {@link LocaleContextHolder} 的环境使用：请求的
     * {@code Accept-Language} 由 {@code ServerWebExchange#getLocaleContext()} 解析，
     * 调用方把 Locale 直接传进来，不再依赖线程局部变量（反应式链在 Redis / IO 后可能已换线程）。
     *
     * @param msgKey 文案 key
     * @param locale 目标语言；为 null 时按 MessageSource 的默认 Locale 处理
     */
    public static String resolve(String msgKey, Locale locale) {
        return resolveInternal(msgKey, locale, new Object[0]);
    }

    /** 出口解析的公共实现：哨兵判定 + 缺失上报，与「有参 / 无参」两个入口共用 */
    private static String resolveInternal(String msgKey, @Nullable Locale locale, Object... args) {
        if (msgKey == null || msgKey.isBlank()) {
            return "";
        }
        if (messageSource == null) {
            return msgKey;
        }
        String text = msgOrDefault(msgKey, args, MISSING_TEXT, locale);
        // useCodeAsDefaultMessage=true 时未命中会原样返回 code，与哨兵一起覆盖「有参 / 无参」两条路径
        if (MISSING_TEXT.equals(text) || msgKey.equals(text)) {
            log.warn("国际化文案缺失: {}", msgKey);
            missingKeyListener.accept(msgKey);
            return msgKey;
        }
        return text;
    }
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
            return messageSource.getMessage(code, normalizeArgs(args), locale);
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
        return msgOrDefault(code, args, defaultMessage, localeSupplier.get());
    }

    /** 带 Locale 的默认值解析：供 {@link #resolve(String, Locale)} 与常规入口共用 */
    private static String msgOrDefault(String code, Object[] args, String defaultMessage, @Nullable Locale locale) {
        if (messageSource == null) {
            return defaultMessage;
        }
        try {
            return messageSource.getMessage(code, args == null ? null : normalizeArgs(args), defaultMessage, locale);
        } catch (Exception e) {
            return defaultMessage;
        }
    }

    /**
     * 把数值参数转成字符串，避免 {@code MessageFormat} 按语言加千分位
     * <p>
     * 文案里只写 {@code {0}} 时，Spring 仍会用 {@code MessageFormat} 格式化参数，
     * 而它对 {@link Number} 会套 {@code NumberFormat}：productId 999999 会被写成
     * 「999,999」，金额 1299.5 在德语区还会变成「1.299,5」。占位符里放的多是 id、数量这类
     * 标识性数值，加分组符号既难看也没意义，所以统一先 toString 一次，让 {@code {0}} 原样输出。
     * <p>
     * <b>约束</b>：文案中不要再写带类型的占位符（{@code {0,number,#}}、{@code {0,date}}）——
     * 参数已经变成字符串，{@code MessageFormat} 会按类型强转失败。当前全仓库没有这种写法，
     * 新增文案保持 {@code {0}} 即可；确实需要格式化日期/金额时，在调用方先格式化成字符串。
     */
    private static Object[] normalizeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return args;
        }
        Object[] normalized = args;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Number number) {
                if (normalized == args) {
                    normalized = args.clone();
                }
                normalized[i] = number.toString();
            }
        }
        return normalized;
    }

}