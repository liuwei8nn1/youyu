package com.youyu.common.util;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * 时间日期处理工具类<br>
 * <p>
 * 本类统一使用 {@link java.time}（JSR-310）体系，不使用已过时的 {@link java.util.Date}。
 * 核心设计：
 * <ul>
 *     <li>实体/VO 层统一使用 {@link LocalDateTime}（本项目的统一约定）</li>
 *     <li>提供 {@link LocalDateTime}、{@link LocalDate}、{@link Instant}、毫秒时间戳之间的互转</li>
 *     <li>提供线程安全的格式化/解析（{@link DateTimeFormatter}）</li>
 *     <li>提供常见的日期计算与判断</li>
 *     <li>提供基于 {@link ZoneId} 的时区转换能力（显式时区重载 + 跨时区快捷方法）</li>
 * </ul>
 *
 * <h3>关于 {@link java.time.Instant}（瞬时点）</h3>
 * <p>
 * {@link Instant} 表示时间轴上的一个<b>绝对时刻</b>（精确到纳秒），它<b>不带时区、不带日历</b>，
 * 本质上是“从 1970-01-01T00:00:00Z（UTC）起经过的时长”。因为它是绝对的，所以它是<b>跨时区最安全
 * 的中转类型</b>：无论服务器在哪个时区，同一个瞬时点对应的 {@code Instant} 都相同。
 * <ul>
 *     <li>常用获取：{@code Instant.now()}（等价于 UTC 当前时刻）</li>
 *     <li>常用转换：{@code Instant <-> LocalDateTime}（需借助 {@link ZoneId}）</li>
 *     <li>与时间戳：{@code instant.toEpochMilli()} / {@code Instant.ofEpochMilli(ms)}</li>
 * </ul>
 * <p>
 * 一句话总结时间语义：
 * <ul>
 *     <li>{@link LocalDateTime} / {@link LocalDate} = 某地 “墙上时钟” 的时间，<b>不含时区</b></li>
 *     <li>{@link Instant} / 毫秒时间戳 = 绝对的物理时刻，<b>跨时区唯一</b></li>
 *     <li>{@link ZonedDateTime} = 墙上时间 + {@link ZoneId}，表达“某时区该显示几点”</li>
 * </ul>
 *
 * <h3>时区能力说明</h3>
 * <p>
 * 本类提供两套互转入口：
 * <ul>
 *     <li><b>无时区重载</b>（如 {@link #toEpochMilli(LocalDateTime)}）：内部使用系统默认时区
 *         {@link ZoneId#systemDefault()}，适合“存储/展示都在同一 JVM” 的常规场景</li>
 *     <li><b>显式时区重载</b>（如 {@link #toEpochMilli(LocalDateTime, ZoneId)}）：由调用方指定 {@link ZoneId}，
 *         适合确定性要求高或跨时区的场景</li>
 * </ul>
 * 推荐的跨时区实践：<b>存储/传输用 {@link Instant} 或毫秒时间戳，展示层才转成目标时区的
 * {@link LocalDateTime}</b>。参见 {@link #convertZone(LocalDateTime, ZoneId, ZoneId)}。
 * <p>
 * 为什么用 {@code java.time} 而非 {@code java.util.Date}：
 * <ul>
 *     <li>{@code Date} 可变且非线程安全，{@code java.time} 不可变且线程安全</li>
 *     <li>{@code Date} 大量方法已废弃，处理复杂需借助 {@code Calendar}/{@code SimpleDateFormat}（均非线程安全）</li>
 *     <li>{@code java.time} API 表达力更强（fluent 链式调用），如 {@code plusDays()}/{@code with(TemporalAdjusters...)}</li>
 * </ul>
 */
public abstract class DateUtil {

    // ==================== 常用格式常量 ====================

    /** 日期格式：yyyy-MM-dd */
    public static final String NORM_DATE_PATTERN = "yyyy-MM-dd";
    /** 日期时间格式：yyyy-MM-dd HH:mm:ss */
    public static final String NORM_DATETIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    /** 日期时间格式（毫秒）：yyyy-MM-dd HH:mm:ss.SSS */
    public static final String NORM_DATETIME_MS_PATTERN = "yyyy-MM-dd HH:mm:ss.SSS";
    /** 紧凑日期格式：yyyyMMdd */
    public static final String PURE_DATE_PATTERN = "yyyyMMdd";
    /** 紧凑日期时间格式：yyyyMMddHHmmss */
    public static final String PURE_DATETIME_PATTERN = "yyyyMMddHHmmss";
    /** 时间格式：HH:mm:ss */
    public static final String NORM_TIME_PATTERN = "HH:mm:ss";

    /** 线程安全的格式化器：yyyy-MM-dd */
    public static final DateTimeFormatter NORM_DATE_FORMATTER = DateTimeFormatter.ofPattern(NORM_DATE_PATTERN);
    /** 线程安全的格式化器：yyyy-MM-dd HH:mm:ss */
    public static final DateTimeFormatter NORM_DATETIME_FORMATTER = DateTimeFormatter.ofPattern(NORM_DATETIME_PATTERN);
    /** 线程安全的格式化器：yyyy-MM-dd HH:mm:ss.SSS */
    public static final DateTimeFormatter NORM_DATETIME_MS_FORMATTER = DateTimeFormatter.ofPattern(NORM_DATETIME_MS_PATTERN);
    /** 线程安全的格式化器：yyyyMMdd */
    public static final DateTimeFormatter PURE_DATE_FORMATTER = DateTimeFormatter.ofPattern(PURE_DATE_PATTERN);
    /** 线程安全的格式化器：yyyyMMddHHmmss */
    public static final DateTimeFormatter PURE_DATETIME_FORMATTER = DateTimeFormatter.ofPattern(PURE_DATETIME_PATTERN);
    /** 线程安全的格式化器：HH:mm:ss */
    public static final DateTimeFormatter NORM_TIME_FORMATTER = DateTimeFormatter.ofPattern(NORM_TIME_PATTERN);

    /**
     * 默认业务时区（当前取系统默认时区）。
     * <p>
     * 无参重载方法内部一律使用该时区。若业务对时区有强约束（例如固定 UTC+8/UTC），建议改为可配置
     * 的常量（如 {@code ZoneId.of("Asia/Shanghai")}），以保证不随服务器环境漂移。
     */
    private static final ZoneId DEFAULT_ZONE = ZoneId.systemDefault();

    private DateUtil() {
        // 防止实例化
    }

    // ==================== 当前时间 ====================

    /**
     * 当前时间（日期 + 时间）
     *
     * @return 当前 {@link LocalDateTime}
     */
    public static LocalDateTime now() {
        return LocalDateTime.now();
    }

    /**
     * 指定时区的当前时间（日期 + 时间）
     *
     * @param zone 目标时区
     * @return 该时区下的当前 {@link LocalDateTime}
     */
    public static LocalDateTime now(@NonNull ZoneId zone) {
        return LocalDateTime.now(zone);
    }

    /**
     * 当前日期
     *
     * @return 当前 {@link LocalDate}
     */
    public static LocalDate today() {
        return LocalDate.now();
    }

    /**
     * 指定时区的当前日期
     *
     * @param zone 目标时区
     * @return 该时区下的当前 {@link LocalDate}
     */
    public static LocalDate today(@NonNull ZoneId zone) {
        return LocalDate.now(zone);
    }

    /**
     * 当前时间（仅时间）
     *
     * @return 当前 {@link LocalTime}
     */
    public static LocalTime currentTime() {
        return LocalTime.now();
    }

    /**
     * 当前时间的毫秒时间戳
     *
     * @return 系统当前毫秒时间戳
     */
    public static long millis() {
        return System.currentTimeMillis();
    }

    // ==================== 时间戳互转 ====================

    /**
     * 毫秒时间戳 → {@link LocalDateTime}（使用当前系统默认时区）
     *
     * @param epochMilli 毫秒时间戳
     * @return 对应的 {@link LocalDateTime}
     */
    public static LocalDateTime localDateTime(long epochMilli) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), DEFAULT_ZONE);
    }

    /**
     * 毫秒时间戳 → 指定时区的 {@link LocalDateTime}
     *
     * @param epochMilli 毫秒时间戳
     * @param zone       目标时区
     * @return 该时区下对应的 {@link LocalDateTime}
     */
    public static LocalDateTime localDateTime(long epochMilli, @NonNull ZoneId zone) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), zone);
    }

    /**
     * 秒时间戳 → {@link LocalDateTime}（使用当前系统默认时区）
     *
     * @param epochSecond 秒时间戳
     * @return 对应的 {@link LocalDateTime}
     */
    public static LocalDateTime ofEpochSecond(long epochSecond) {
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(epochSecond), DEFAULT_ZONE);
    }

    /**
     * 秒时间戳 → 指定时区的 {@link LocalDateTime}
     *
     * @param epochSecond 秒时间戳
     * @param zone        目标时区
     * @return 该时区下对应的 {@link LocalDateTime}
     */
    public static LocalDateTime ofEpochSecond(long epochSecond, @NonNull ZoneId zone) {
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(epochSecond), zone);
    }

    /**
     * 毫秒时间戳 → {@link LocalDate}（使用当前系统默认时区）
     *
     * @param epochMilli 毫秒时间戳
     * @return 对应的 {@link LocalDate}
     */
    public static LocalDate localDate(long epochMilli) {
        return localDateTime(epochMilli).toLocalDate();
    }

    /**
     * 毫秒时间戳 → 指定时区的 {@link LocalDate}
     *
     * @param epochMilli 毫秒时间戳
     * @param zone       目标时区
     * @return 该时区下对应的 {@link LocalDate}
     */
    public static LocalDate localDate(long epochMilli, @NonNull ZoneId zone) {
        return localDateTime(epochMilli, zone).toLocalDate();
    }

    /**
     * {@link LocalDateTime} → 毫秒时间戳（按系统默认时区理解）
     *
     * @param dateTime 日期时间
     * @return 对应的毫秒时间戳
     */
    public static long toEpochMilli(@NonNull LocalDateTime dateTime) {
        return dateTime.atZone(DEFAULT_ZONE).toInstant().toEpochMilli();
    }

    /**
     * {@link LocalDateTime} → 毫秒时间戳（显式指定 {@code dateTime} 所属时区）
     * <p>
     * <b>注意：</b>必须传入 {@code dateTime} 实际“墙上时间”对应的时区，否则换算出的物理时刻会偏移。
     *
     * @param dateTime 日期时间
     * @param zone     该日期时间所属的时区
     * @return 对应的毫秒时间戳
     */
    public static long toEpochMilli(@NonNull LocalDateTime dateTime, @NonNull ZoneId zone) {
        return dateTime.atZone(zone).toInstant().toEpochMilli();
    }

    /**
     * {@link LocalDate} → 毫秒时间戳（当天 00:00:00，按系统默认时区理解）
     *
     * @param date 日期
     * @return 当天开始时刻对应的毫秒时间戳
     */
    public static long toEpochMilli(@NonNull LocalDate date) {
        return date.atStartOfDay(DEFAULT_ZONE).toInstant().toEpochMilli();
    }

    /**
     * {@link LocalDate} → 毫秒时间戳（当天 00:00:00，显式指定时区）
     *
     * @param date 日期
     * @param zone 该日期所属的时区
     * @return 当天开始时刻对应的毫秒时间戳
     */
    public static long toEpochMilli(@NonNull LocalDate date, @NonNull ZoneId zone) {
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /**
     * {@link LocalDateTime} → {@link Instant}（按系统默认时区理解）
     *
     * @param dateTime 日期时间
     * @return 对应的 {@link Instant}
     */
    public static Instant toInstant(@NonNull LocalDateTime dateTime) {
        return dateTime.atZone(DEFAULT_ZONE).toInstant();
    }

    /**
     * {@link LocalDateTime} → {@link Instant}（显式指定所属时区）
     *
     * @param dateTime 日期时间
     * @param zone     该日期时间所属的时区
     * @return 对应的 {@link Instant}
     */
    public static Instant toInstant(@NonNull LocalDateTime dateTime, @NonNull ZoneId zone) {
        return dateTime.atZone(zone).toInstant();
    }

    /**
     * {@link Instant} → {@link LocalDateTime}（使用当前系统默认时区）
     *
     * @param instant 瞬时点
     * @return 对应的 {@link LocalDateTime}
     */
    public static LocalDateTime localDateTime(@NonNull Instant instant) {
        return LocalDateTime.ofInstant(instant, DEFAULT_ZONE);
    }

    /**
     * {@link Instant} → 指定时区的 {@link LocalDateTime}
     *
     * @param instant 瞬时点
     * @param zone    目标时区
     * @return 该时区下对应的 {@link LocalDateTime}
     */
    public static LocalDateTime localDateTime(@NonNull Instant instant, @NonNull ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone);
    }

    // ==================== 时区转换 ====================

    /**
     * 为 {@link LocalDateTime} 赋予一个时区，得到带时区的 {@link ZonedDateTime}
     * <p>
     * 仅“贴上”时区标签，<b>不改变</b>其墙钟时间（本地时刻不变），适用于“这个时间就是某时区的墙钟时间”的场景。
     *
     * @param dateTime 日期时间
     * @param zone     要赋予的时区
     * @return 带时区的 {@link ZonedDateTime}
     */
    public static ZonedDateTime atZone(@NonNull LocalDateTime dateTime, @NonNull ZoneId zone) {
        return dateTime.atZone(zone);
    }

    /**
     * 将 {@link LocalDateTime} 从 {@code fromZone} 时区转换成 {@code toZone} 时区的墙钟时间（快捷方法）
     * <p>
     * 语义：把 {@code dateTime} 视为 {@code fromZone} 的墙钟时间，计算出同一物理时刻在 {@code toZone} 应显示的
     * 墙钟时间。<br>
     * 典型用途：把一个以“北京时间”理解的 {@code LocalDateTime} 显示成“东京时间”：
     * <pre>{@code
     * // 2026-07-28 10:00 视为北京时间 -> 东京时间（东京比北京快 1 小时）为 11:00
     * LocalDateTime tokyo = DateUtil.convertZone(
     *         LocalDateTime.of(2026,7,28,10,0),
     *         ZoneId.of("Asia/Shanghai"),
     *         ZoneId.of("Asia/Tokyo"));
     * }</pre>
     *
     * @param dateTime  墙钟时间
     * @param fromZone  该墙钟时间所属的源时区
     * @param toZone    目标时区
     * @return 目标时区下的墙钟时间
     */
    public static LocalDateTime convertZone(@NonNull LocalDateTime dateTime, @NonNull ZoneId fromZone, @NonNull ZoneId toZone) {
        return dateTime.atZone(fromZone).withZoneSameInstant(toZone).toLocalDateTime();
    }

    /**
     * 将 {@link Instant} 转换为指定时区的墙钟时间（瞬时点 → 某时区显示几点）
     * <p>
     * 这是<b>推荐</b>的跨时区方式：先得到绝对的 {@link Instant}（或毫秒），再转为需要展示的时区。
     *
     * @param instant 瞬时点
     * @param zone    目标时区
     * @return 该时区下的墙钟时间
     */
    public static LocalDateTime convertToZone(@NonNull Instant instant, @NonNull ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone);
    }

    /**
     * 将毫秒时间戳转换为指定时区的墙钟时间（毫秒 → 某时区显示几点）
     *
     * @param epochMilli 毫秒时间戳
     * @param zone       目标时区
     * @return 该时区下的墙钟时间
     */
    public static LocalDateTime convertToZone(long epochMilli, @NonNull ZoneId zone) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), zone);
    }

    // ==================== 格式化 ====================

    /**
     * 格式化为 yyyy-MM-dd HH:mm:ss
     *
     * @param dateTime 日期时间
     * @return 格式化后的字符串；{@code dateTime} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String format(@Nullable LocalDateTime dateTime) {
        return format(dateTime, NORM_DATETIME_FORMATTER);
    }

    /**
     * 按指定的 {@link DateTimeFormatter} 格式化
     *
     * @param dateTime  日期时间
     * @param formatter 格式化器
     * @return 格式化后的字符串；{@code dateTime} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String format(@Nullable LocalDateTime dateTime, @NonNull DateTimeFormatter formatter) {
        return dateTime == null ? null : dateTime.format(formatter);
    }

    /**
     * 格式化为 yyyy-MM-dd
     *
     * @param date 日期
     * @return 格式化后的字符串；{@code date} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String formatDate(@Nullable LocalDate date) {
        return formatDate(date, NORM_DATE_FORMATTER);
    }

    /**
     * 按指定的 {@link DateTimeFormatter} 格式化日期
     *
     * @param date      日期
     * @param formatter 格式化器
     * @return 格式化后的字符串；{@code date} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String formatDate(@Nullable LocalDate date, @NonNull DateTimeFormatter formatter) {
        return date == null ? null : date.format(formatter);
    }

    /**
     * 按指定的格式模式格式化（每次调用都会创建新的 {@link DateTimeFormatter}，适合低频场景）
     *
     * @param dateTime 日期时间
     * @param pattern  格式模式，如 {@code yyyy年MM月dd日}
     * @return 格式化后的字符串；{@code dateTime} 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static String format(@Nullable LocalDateTime dateTime, @NonNull String pattern) {
        return dateTime == null ? null : dateTime.format(DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 小时时间戳（当天 HH:mm:ss 对应毫秒值）
     *
     * @param time 时间
     * @return 当天自 00:00:00 起的毫秒数
     */
    public static long toMillisOfDay(@NonNull LocalTime time) {
        return time.toNanoOfDay() / 1_000_000L;
    }

    // ==================== 解析 ====================

    /**
     * 解析 yyyy-MM-dd HH:mm:ss 格式字符串为 {@link LocalDateTime}
     *
     * @param text 待解析字符串
     * @return 解析结果；{@code text} 为 {@code null} 或空白时返回 {@code null}
     */
    @Nullable
    public static LocalDateTime parse(@Nullable String text) {
        return parse(text, NORM_DATETIME_FORMATTER);
    }

    /**
     * 按指定的 {@link DateTimeFormatter} 解析为 {@link LocalDateTime}
     *
     * @param text      待解析字符串
     * @param formatter 格式化器
     * @return 解析结果；{@code text} 为 {@code null} 或空白时返回 {@code null}
     */
    @Nullable
    public static LocalDateTime parse(@Nullable String text, @NonNull DateTimeFormatter formatter) {
        if (StringUtil.isBlank(text)) {
            return null;
        }
        return LocalDateTime.parse(text, formatter);
    }

    /**
     * 解析 yyyy-MM-dd 格式字符串为 {@link LocalDate}
     *
     * @param text 待解析字符串
     * @return 解析结果；{@code text} 为 {@code null} 或空白时返回 {@code null}
     */
    @Nullable
    public static LocalDate parseDate(@Nullable String text) {
        return parseDate(text, NORM_DATE_FORMATTER);
    }

    /**
     * 按指定的 {@link DateTimeFormatter} 解析为 {@link LocalDate}
     *
     * @param text      待解析字符串
     * @param formatter 格式化器 see {@link DateUtil#NORM_DATE_FORMATTER }
     * @return 解析结果；{@code text} 为 {@code null} 或空白时返回 {@code null}
     */
    @Nullable
    public static LocalDate parseDate(@Nullable String text, @NonNull DateTimeFormatter formatter) {
        if (StringUtil.isBlank(text)) {
            return null;
        }
        return LocalDate.parse(text, formatter);
    }

    // ==================== 日期计算 ====================

    /**
     * 昨天
     *
     * @return 昨天日期
     */
    public static LocalDate yesterday() {
        return today().minusDays(1);
    }

    /**
     * 明天
     *
     * @return 明天日期
     */
    public static LocalDate tomorrow() {
        return today().plusDays(1);
    }

    /**
     * 指定日期加减天数
     *
     * @param date 基准日期
     * @param days 天数（负数表示向前）
     * @return 计算后的日期
     */
    public static LocalDate plusDays(@NonNull LocalDate date, long days) {
        return date.plusDays(days);
    }

    /**
     * 指定日期时间加减天数
     *
     * @param dateTime 基准日期时间
     * @param days     天数（负数表示向前）
     * @return 计算后的日期时间
     */
    public static LocalDateTime plusDays(@NonNull LocalDateTime dateTime, long days) {
        return dateTime.plusDays(days);
    }

    /**
     * 指定日期时间的小时
     *
     * @param dateTime 日期时间
     * @return 小时数（0-23）
     */
    public static int hour(@NonNull LocalDateTime dateTime) {
        return dateTime.getHour();
    }

    // ==================== 区间边界 ====================

    /**
     * 当天的开始时刻（00:00:00）
     *
     * @return 当天 00:00:00
     */
    public static LocalDateTime startOfToday() {
        return LocalDate.now().atStartOfDay();
    }

    /**
     * 当天的结束时刻（23:59:59.999999999）
     *
     * @return 当天 23:59:59.999999999
     */
    public static LocalDateTime endOfToday() {
        return LocalDate.now().atTime(LocalTime.MAX);
    }

    /**
     * 指定日期的开始时刻（00:00:00）
     *
     * @param date 日期
     * @return 指定日期 00:00:00
     */
    public static LocalDateTime startOfDay(@NonNull LocalDate date) {
        return date.atStartOfDay();
    }

    /**
     * 指定日期的结束时刻（23:59:59.999999999）
     *
     * @param date 日期
     * @return 指定日期 23:59:59.999999999
     */
    public static LocalDateTime endOfDay(@NonNull LocalDate date) {
        return date.atTime(LocalTime.MAX);
    }

    /**
     * 本月第一天
     *
     * @param date 基准日期
     * @return 所在月份的第一天
     */
    public static LocalDate firstDayOfMonth(@NonNull LocalDate date) {
        return date.withDayOfMonth(1);
    }

    /**
     * 本月最后一天
     *
     * @param date 基准日期
     * @return 所在月份的最后一天
     */
    public static LocalDate lastDayOfMonth(@NonNull LocalDate date) {
        return date.with(TemporalAdjusters.lastDayOfMonth());
    }

    /**
     * 指定日期所在周的第一天（周一，该周属于日期所在的那一周）
     *
     * @param date 基准日期
     * @return 所在周的周一
     */
    public static LocalDate firstDayOfWeek(@NonNull LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * 返回当天距第二天 00:00:00 的剩余毫秒数<br>
     * 典型用途：按天场景下为 Redis key 设置“今天结束前”的过期时间
     *
     * @return 当天剩余毫秒数（取值范围 1 ~ 86400000）
     */
    public static long millisUntilEndOfDay() {
        return millisUntilEndOfDay(LocalDateTime.now());
    }

    /**
     * 返回指定时间距第二天 00:00:00 的剩余毫秒数
     *
     * @param dateTime 基准日期时间
     * @return 距次日 00:00:00 的剩余毫秒数（取值范围 1 ~ 86400000）
     */
    public static long millisUntilEndOfDay(@NonNull LocalDateTime dateTime) {
        LocalDateTime nextDay = dateTime.toLocalDate().plusDays(1).atStartOfDay();
        return ChronoUnit.MILLIS.between(dateTime, nextDay);
    }

    // ==================== 跨时区「按天」区间 ====================

    /**
     * 指定时区下，某一天的开始时刻
     * <p>
     * 返回 {@link Instant} 而非 {@link LocalDateTime}，因为调用方通常要拿它去查库
     * （库里存的是 UTC），少一次隐式换算就少一次错时区的机会。
     * <p>
     * <b>为什么用 {@code atStartOfDay(zone)} 而不是 {@code atTime(0, 0)}</b>：
     * 某些时区在夏令时切换当天<b>不存在 00:00</b>（例如巴西 2018-11-04 零点直接跳到 01:00），
     * {@code atStartOfDay} 会返回该天的第一个合法瞬间，而硬编码 00:00 会得到一个偏移过的时刻。
     *
     * @param date 目标日期（该时区下的日历日）
     * @param zone 目标时区
     * @return 该天第一个瞬间
     */
    public static Instant instantStartOfDay(@NonNull LocalDate date, @NonNull ZoneId zone) {
        return date.atStartOfDay(zone).toInstant();
    }

    /**
     * 指定时区下，某一天的结束时刻（次日 00:00，<b>不含</b>）
     * <p>
     * 刻意返回"次日开始"而不是"当天 23:59:59.999"：
     * <ul>
     *     <li>配合 {@code >= start AND < end} 才是真正无缝隙的区间，
     *         用 {@code <= 23:59:59} 会漏掉 23:59:59.5 这类数据</li>
     *     <li>不同时区、不同精度下"最后一毫秒"都不一样，而"下一天的开始"永远明确</li>
     * </ul>
     *
     * @param date 目标日期（该时区下的日历日）
     * @param zone 目标时区
     * @return 次日第一个瞬间（作为开区间终点）
     */
    public static Instant instantEndOfDayExclusive(@NonNull LocalDate date, @NonNull ZoneId zone) {
        return date.plusDays(1).atStartOfDay(zone).toInstant();
    }

    /**
     * 指定时区下，「昨天」的开始时刻
     * <p>
     * 注意是<b>先落到该时区的日历日</b>再减一天，不是「24 小时前」：
     * <pre>{@code
     * // UTC+8 的 11-23 10:00，商户在 UTC-3（此刻他那边还是 11-22 23:00）
     * Instant start = DateUtil.instantStartOfYesterday(now, ZoneId.of("America/Sao_Paulo"));
     * // -> 2026-11-21T03:00:00Z，换算到 UTC+8 是 11-21 11:00
     * }</pre>
     *
     * @param now  当前时刻（任意时区的 Instant 均可）
     * @param zone 用于判定"昨天是哪一天"的时区
     * @return 该时区昨天的第一个瞬间
     */
    public static Instant instantStartOfYesterday(@NonNull Instant now, @NonNull ZoneId zone) {
        return instantStartOfDay(now.atZone(zone).toLocalDate().minusDays(1), zone);
    }

    /**
     * 指定时区下，「昨天」的结束时刻（即今天的开始，<b>不含</b>）
     *
     * @param now  当前时刻
     * @param zone 用于判定"昨天是哪一天"的时区
     * @return 该时区今天的第一个瞬间（作为昨天区间的开区间终点）
     */
    public static Instant instantEndOfYesterdayExclusive(@NonNull Instant now, @NonNull ZoneId zone) {
        return instantStartOfDay(now.atZone(zone).toLocalDate(), zone);
    }

    /**
     * 校验时区 ID 是否合法（可被 {@link ZoneId#of(String)} 解析）
     * <p>
     * 典型用途：从库里读出商户配置的时区字符串、或接收客户端传入时先校验，
     * 避免脏数据在业务计算时才抛异常。
     * <p>
     * <b>注意</b>：{@code "-03:00"} 这类固定偏移也能通过校验（它是合法的 {@link java.time.ZoneOffset}），
     * 但固定偏移不携带夏令时规则。若语义上要求 IANA 时区，还需额外排除
     * {@code ZoneId.of(id) instanceof ZoneOffset} 的情况。
     *
     * @param zoneId 时区 ID，如 {@code Asia/Shanghai}、{@code America/Sao_Paulo}
     * @return 可解析返回 {@code true}；null、空白或非法返回 {@code false}
     */
    public static boolean isValidZone(@Nullable String zoneId) {
        if (StringUtil.isBlank(zoneId)) {
            return false;
        }
        try {
            ZoneId.of(zoneId);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    // ==================== 日期判断与间隔 ====================

    /**
     * 判断两个日期是否同一天
     *
     * @param d1 日期 1
     * @param d2 日期 2
     * @return 同一天返回 {@code true}；任一为 {@code null} 返回 {@code false}
     */
    public static boolean isSameDay(@Nullable LocalDate d1, @Nullable LocalDate d2) {
        return d1 != null && d2 != null && d1.isEqual(d2);
    }

    /**
     * 判断是否 {@code date} 在 {@code base} 之前（不含相等）
     *
     * @param date 被判断日期
     * @param base 基准日期
     * @return 早于返回 {@code true}
     */
    public static boolean isBefore(@NonNull LocalDate date, @NonNull LocalDate base) {
        return date.isBefore(base);
    }

    /**
     * 判断是否 {@code date} 在 {@code base} 之后（不含相等）
     *
     * @param date 被判断日期
     * @param base 基准日期
     * @return 晚于返回 {@code true}
     */
    public static boolean isAfter(@NonNull LocalDate date, @NonNull LocalDate base) {
        return date.isAfter(base);
    }

    /**
     * 计算两个日期之间的天数（绝对值）
     *
     * @param d1 日期 1
     * @param d2 日期 2
     * @return 间隔天数（非负）；任一为 {@code null} 返回 -1
     */
    public static long betweenDays(@Nullable LocalDate d1, @Nullable LocalDate d2) {
        if (d1 == null || d2 == null) {
            return -1L;
        }
        return Math.abs(ChronoUnit.DAYS.between(d1, d2));
    }

    /**
     * 判断指定年份是否闰年
     *
     * @param year 年份
     * @return 闰年返回 {@code true}
     */
    public static boolean isLeapYear(int year) {
        return java.time.Year.isLeap(year);
    }

    /**
     * 判断指定日期时间是否处于 [start, end] 闭区间内（含边界）
     *
     * @param dateTime 被判断的日期时间
     * @param start    开始（可为 null 表示不限制）
     * @param end      结束（可为 null 表示不限制）
     * @return 处于区间内返回 {@code true}
     */
    public static boolean inRange(@NonNull LocalDateTime dateTime, @Nullable LocalDateTime start, @Nullable LocalDateTime end) {
        boolean afterStart = start == null || !dateTime.isBefore(start);
        boolean beforeEnd = end == null || !dateTime.isAfter(end);
        return afterStart && beforeEnd;
    }

}
