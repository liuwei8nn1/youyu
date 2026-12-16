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
     * 解析已知是 i18n key 的文案：<b>异常构造、断言、表单校验、出口兜底共用这一个入口</b>。
     * <p>
     * 与 {@link #msg(String, Object...)} 的区别不是「省一次异常」：默认配置
     * {@code spring.messages.use-code-as-default-message=true}（见 {@code I18nEnvironmentPostProcessor}），
     * 三参 {@code getMessage(code, args, locale)} 未命中时同样直接返回 code，不会抛
     * {@code NoSuchMessageException} —— {@code msg} 里那个 catch 只是模板写坏时的兜底。
     * <p>
     * 真正的区别是<b>能判定「未命中」</b>：这里走四参、用哨兵当默认值，命中哨兵就说明 key 漏配，
     * 可以上报 {@code youyu.i18n.missing{key}}；{@code msg} 拿到的是 code 本身，与「文案恰好等于 key」
     * 区分不开，只能静默返回。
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
     * 显式指定 Locale 的解析入口。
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
        return msgOrDefault(code, args, defaultMessage, localeSupplier.get());
    }

    /** 带 Locale 的默认值解析：供 {@link #resolve(String, Locale)} 与常规入口共用 */
    private static String msgOrDefault(String code, Object[] args, String defaultMessage, @Nullable Locale locale) {
        if (messageSource == null) {
            return defaultMessage;
        }
        try {
            return messageSource.getMessage(code, args, defaultMessage, locale);
        } catch (Exception e) {
            return defaultMessage;
        }
    }

}