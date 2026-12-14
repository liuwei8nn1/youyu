package com.youyu.common.validator;

import java.lang.Character.UnicodeScript;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import com.youyu.common.i18n.AssertParam;
import com.youyu.common.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

/**
 * 验证辅助工具类
 * <p>
 * 提供常用的验证相关工具方法，包括：
 * 1. 格式验证（邮箱、手机号、真实姓名等）
 * 2. 日期转换
 * 3. 金额计算
 * 4. 中文字符判断
 * <p>
 * 该类包含多个静态匹配器和解析器，供验证器使用。
 *
 * @since 1.0
 */
public class ValidateHelper {

	/** 邮箱正则表达式模式 */
	public static final Pattern EMAIL_PATTERN = Pattern.compile("^\\w+(?:\\.?[\\w-]+)*@[a-zA-Z0-9]+(?:[-.][a-zA-Z0-9]+)*\\.[a-zA-Z]+$");

	/** 四舍五入模式 */
	public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

	/** 手机号匹配器：11位数字，以1开头 */
	public static final Predicate<String> PHONE_MATCHER = phone -> NumberUtil.isNumber(phone, 11) && phone.charAt(0) == '1';

	/** 真实姓名匹配器：2-6位中文 */
	public static final Predicate<String> REAL_NAME_MATCHER = ValidateHelper::matchRealName;

	/** 日期解析器：自动识别多种日期格式 */
	public static final Function<String, LocalDateTime> DATE_PARSER = str -> convertToDateTime(str, false);

	/** 邮箱匹配器 */
	public static final Predicate<String> EMAIL_MATCHER = ValidateHelper::matchEmail;

	/**
	 * 校验用户真实姓名是否合规（必须是 2~6位 中文）
	 */
	public static boolean matchRealName(String realName) {
		if (realName == null) {
			return false;
		}
		final int length = realName.length();
		if (length < 2 || length > 6) {
			return false;
		}
		return isAllChinese(realName);
	}

	/**
	 * 匹配邮箱
	 */
	public static boolean matchEmail(String email) {
		return StringUtil.notEmpty(email) && EMAIL_PATTERN.matcher(email).matches();
	}

	/**
	 * 完整的判断中文汉字和符号
	 *
	 * @param strName 需要判断的字符串
	 */
	public static boolean isAllChinese(String strName) {
		final int len = strName.length();
		for (int i = 0; i < len; ) {
			int codepoint = strName.codePointAt(i);
			if (UnicodeScript.of(codepoint) != UnicodeScript.HAN) {
				return false;
			}
			i += Character.charCount(codepoint);
		}
		return len > 0;
	}

	/**
	 * 将字符串智能转换为 {@link LocalDateTime}，自动识别多种常见日期格式
	 * <p>
	 * 按字符串长度自动识别格式：
	 * <ul>
	 *     <li>6 位：yyyyMM（当天为该月第一天）</li>
	 *     <li>7 位：yyyy-MM（当天为该月第一天）</li>
	 *     <li>8 位：yyyyMMdd</li>
	 *     <li>10 位：yyyy-MM-dd</li>
	 *     <li>11 位：yyyy年MM月dd日</li>
	 *     <li>13 位：纯数字视为毫秒时间戳；否则为 yyyy-MM-dd HH</li>
	 *     <li>16 位：yyyy-MM-dd HH:mm</li>
	 *     <li>19 位：yyyy-MM-dd HH:mm:ss</li>
	 *     <li>23 位：yyyy-MM-dd HH:mm:ss.SSS</li>
	 * </ul>
	 * 纯日期格式（不含时间部分）统一按当天 00:00:00 返回。
	 *
	 * @param source          待转换的字符串
	 * @param ignoreException 为 {@code true} 时转换失败返回 {@code null}，否则抛出异常
	 * @return 转换后的 {@link LocalDateTime}
	 */
	@SuppressWarnings("ConstantValue")
	@Nullable
	public static LocalDateTime convertToDateTime(String source, final boolean ignoreException) {
		if (StringUtil.isEmpty(source)) {
			return null;
		}
		try {
			return parseDateTimeSmart(source);
		} catch (RuntimeException e) {
			return handleEx(ignoreException, source, e);
		}
	}

	/** 年-月紧凑格式：yyyyMM */
	private static final DateTimeFormatter PURE_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyyMM");
	/** 年-月格式：yyyy-MM */
	private static final DateTimeFormatter YEAR_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");
	/** 月-日时间格式：yyyy-MM-dd HH:mm */
	private static final DateTimeFormatter DATE_TIME_MINUTE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	/** 中文字符串日期格式：yyyy年MM月dd日 */
	private static final DateTimeFormatter CN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy年MM月dd日");

	/**
	 * 按字符串长度识别格式并解析为 {@link LocalDateTime}
	 */
	private static LocalDateTime parseDateTimeSmart(String source) {
		final int len = source.length();
		switch (len) {
			case 6 -> { // yyyyMM
				return LocalDate.parse(source, PURE_MONTH_FORMATTER).withDayOfMonth(1).atStartOfDay();
			}
			case 7 -> { // yyyy-MM
				return LocalDate.parse(source, YEAR_MONTH_FORMATTER).withDayOfMonth(1).atStartOfDay();
			}
			case 8 -> { // yyyyMMdd
				return LocalDate.parse(source, DateUtil.PURE_DATE_FORMATTER).atStartOfDay();
			}
			case 10 -> { // yyyy-MM-dd
				return LocalDate.parse(source, DateUtil.NORM_DATE_FORMATTER).atStartOfDay();
			}
			case 11 -> { // yyyy年MM月dd日
				return LocalDate.parse(source, CN_DATE_FORMATTER).atStartOfDay();
			}
			case 13 -> {
				// 纯数字视为毫秒时间戳，否则按 yyyy-MM-dd HH 解析
				if (source.matches("\\d+")) {
					return DateUtil.localDateTime(Long.parseLong(source));
				}
				LocalDate date = LocalDate.parse(source.substring(0, 10), DateUtil.NORM_DATE_FORMATTER);
				int hour = Integer.parseInt(source.substring(11));
				return date.atTime(hour, 0);
			}
			case 16 -> { // yyyy-MM-dd HH:mm
				return LocalDateTime.parse(source, DATE_TIME_MINUTE_FORMATTER);
			}
			case 19 -> { // yyyy-MM-dd HH:mm:ss
				return LocalDateTime.parse(source, DateUtil.NORM_DATETIME_FORMATTER);
			}
			case 23 -> { // yyyy-MM-dd HH:mm:ss.SSS
				return LocalDateTime.parse(source, DateUtil.NORM_DATETIME_MS_FORMATTER);
			}
			default -> throw new IllegalArgumentException("Unsupported date format: " + source);
		}
	}

	@Nullable
	private static LocalDateTime handleEx(boolean ignoreException, String source, @Nullable Throwable clause) {
		if (ignoreException) {
			return null;
		}
		throw new IllegalArgumentException("Invalid value: " + source, clause);
	}

	/**
	 * 基于 基准数值 {@code baseAmount}、固定值{@code fixedAmount} 和 系数 {@code rate} ，返回一个符合期望的计算结果： 1、如果 {@code fixedAmount} 不为 null，则返回该值 2、如果 {@code rate} 不为 null，则返回 {@code baseAmount * rate} 3、如果 {@code fixedAmount} 和 {@code rate} 都不为 null，则抛出异常
	 *
	 * @param baseAmount 基准数值（总额）
	 * @param fixedAmount 固定数值
	 * @param rate 系数（基于‱，即万分之一）
	 */
	public static Integer calcAmountInt(Integer baseAmount, @Nullable Integer fixedAmount, @Nullable Integer rate) throws IllegalArgumentException {
		return castAsInt(calcAmount(baseAmount, fixedAmount, rate, 1));
	}

	/**
	 * 基于 基准数值 {@code baseAmount}、固定值{@code fixedAmount} 和 系数 {@code rate} ，返回一个符合期望的计算结果： 1、如果 {@code fixedAmount} 不为 null，则返回该值 2、如果 {@code rate} 不为 null，则返回 {@code baseAmount * rate} 3、如果 {@code fixedAmount} 和 {@code rate} 都不为 null，则抛出异常
	 *
	 * @param baseAmount 基准数值（总额）
	 * @param fixedAmount 固定数值
	 * @param rate 系数（基于‱，即万分之一）
	 * @param fixedCount 当基于固定值进行计算时，需要用到的单位数量
	 */
	public static Integer calcAmountInt(Integer baseAmount, @Nullable Integer fixedAmount, @Nullable Integer rate, int fixedCount) throws IllegalArgumentException {
		return castAsInt(calcAmount(baseAmount, fixedAmount, rate, fixedCount));
	}

	/**
	 * 基于 基准数值 {@code baseAmount}、固定值{@code fixedAmount} 和 系数 {@code rate} ，返回一个符合期望的计算结果： 1、如果 {@code fixedAmount} 不为 null，则返回该值 2、如果 {@code rate} 不为 null，则返回 {@code baseAmount * rate} 3、如果 {@code fixedAmount} 和 {@code rate} 都不为 null，则抛出异常
	 *
	 * @param baseAmount 基准数值（总额）
	 * @param fixedAmount 固定数值
	 * @param rate 系数（基于‱，即万分之一）
	 * @param fixedCount 当基于固定值进行计算时，需要用到的单位数量
	 */
	public static long calcAmount(Number baseAmount, @Nullable Number fixedAmount, @Nullable Integer rate, int fixedCount) throws IllegalArgumentException {
		if (fixedAmount != null) {
			AssertParam.assertTrue(rate == null);
			return (long) fixedAmount * fixedCount;
		}
		if (rate != null) {
			return multiplyRate((long) baseAmount, rate);
		}
		return 0L;
	}

	/**
	 * 计算 数值 乘以 系数，并返回与数值 {@code baseAmount} 保持相同单位的计算结果
	 *
	 * @param baseAmount 基准数值
	 * @param rate 系数（基于‱，即万分之一）
	 */
	public static long multiplyRate(long baseAmount, int rate) {
		return BigDecimal.valueOf(baseAmount * rate).divide(Arith.MYRIAD, 0, ValidateHelper.ROUNDING_MODE).longValue();
	}

	/**
	 * 将 long 转换为 int 类型，并确保不会发生数据截断（暂不验证负数值的截取范围）
	 */
	public static int castAsInt(long val) throws IllegalArgumentException {
		// 确保数据转换时不会发生整数数据截断
		if (val > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("number is too large: " + val);
		}
		return (int) val;
	}

	/**
	 * 检查指定的整数是否会超出 int 的最大有效值
	 */
	public static void checkInt(long val) throws IllegalArgumentException {
		// 确保数据转换时不会发生整数数据截断
		if (val > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("number is too large: " + val);
		}
	}

}