package com.youyu.common.validator;

import java.text.MessageFormat;
import java.util.function.Supplier;

import com.youyu.common.i18n.I18N;
import org.apache.commons.lang3.ArrayUtils;

/**
 * 验证错误消息类
 * <p>
 * 封装验证失败时的错误信息，支持国际化和参数化。
 * 使用延迟生成策略，只有在真正需要展示错误时才计算消息内容。
 * <p>
 * 错误消息格式：
 * - 模板 key 以 "@" 开头表示需要国际化（"@validate.required" → {@code validate.required}）；
 *   其余按 {@link MessageFormat} 模板处理，纯文本原样返回
 * - {@code args[0]} 约定是<b>字段文案 key</b>（{@code validate.field.username}），解析成译文后填进 {@code {0}}
 * <p>
 * 解析过程中<b>绝不抛异常</b>：key 漏配时退回 key 本身，模板写坏时退回原文。
 * 这些消息最终会被塞进 Hibernate 的约束违规模板，从 {@code isValid} 里抛出去会被包成
 * {@code ValidationException}（HV000028）→ 500，把参数错误误报成服务端故障。
 * <p>
 * 使用示例：
 * <pre>{@code
 * // 定义错误常量
 * public class ValidateError {
 *     public static final String required = "@validate.required";
 *     public static final String email_invalid = "@validate.email.invalid";
 * }
 * 
 * // 创建错误消息（带参数）：label 传 key，不是中文
 * Supplier<String> error = new ValidateError(ValidateError.required, ValidateError.fieldLabelKey("username"));
 *
 * // 获取错误消息（此时才会进行国际化解析：{0} → 用户名，模板 → {0}不能为空）
 * String message = error.get();  // "用户名不能为空"
 * }</pre>
 *
 * @see com.youyu.common.exception.ClientFaultException
 * @since 1.0
 */
public class ValidateError implements Supplier<String> {

	/** 字段文案 key 前缀：{@code @Check} 没写 key 时按 {@code validate.field.<字段名>} 推导 */
	public static final String FIELD_LABEL_PREFIX = "validate.field.";

	/** 必填验证失败 */
	public static final String required = "@validate.required",
	/** 通用无效验证失败 */
	invalid = "@validate.invalid",
	/** 格式无效验证失败 */
	format_invalid = "@validate.format.invalid",
	/** 邮箱格式无效 */
	email_invalid = format_invalid,
	/** 真实姓名格式无效 */
	real_name_invalid = "@validate.real_name.invalid",
	/** XSS 内容无效（含危险标签/属性/协议） */
	xss_invalid = "@validate.xss.invalid",
	/** 范围验证：小于等于最大值失败 */
	range_le_max_invalid = "@validate.range.le.invalid",
	/** 范围验证：小于最大值失败 */
	range_lt_max_invalid = "@validate.range.lt.invalid",
	/** 范围验证：大于等于最小值失败 */
	range_ge_min_invalid = "@validate.range.ge.invalid",
	/** 范围验证：大于最小值失败 */
	range_gt_min_invalid = "@validate.range.gt.invalid",
	/** 范围验证：小数位数超出限制 */
	range_gt_scale_invalid = "@validate.range.scale.invalid",
	/** 时间验证：早于最小时间 */
	time_min_invalid = "@validate.time.min.invalid",
	/** 时间验证：晚于最大时间 */
	time_max_invalid = "@validate.time.max.invalid",
	/** 当前时间标记 */
	now = "@validate.now",
	/** 字符串长度：小于最小长度 */
	size_string_min_invalid = "@validate.size.string.min.invalid",
	/** 字符串长度：超过最大长度 */
	size_string_max_invalid = "@validate.size.string.max.invalid",
	/** 集合大小：小于最小数量 */
	size_items_min_invalid = "@validate.size.items.min.invalid",
	/** 集合大小：超过最大数量 */
	size_items_max_invalid = "@validate.size.items.max.invalid";

	/** 错误消息 key（可能包含国际化前缀 "@"） */
	protected String key;
	/** 错误消息参数（第一个参数通常是字段标签） */
	protected Object[] args;

	/**
	 * 构造空错误消息
	 */
	public ValidateError() {
	}

	/**
	 * 构造错误消息
	 *
	 * @param key  错误消息 key（以 "@" 开头表示需要国际化）
	 * @param args 错误消息参数（第一个参数通常是字段标签）
	 */
	public ValidateError(String key, Object... args) {
		this.key = key;
		this.args = args;
	}

	/**
	 * 获取错误消息（延迟生成）
	 * <p>
	 * 只有在调用此方法时才会真正解析错误消息
	 *
	 * @return 解析后的错误消息
	 */
	public String get() {
		return resolveError(key, args);
	}

	/**
	 * 解析错误消息
	 * <p>
	 * {@code args[0]} 约定是<b>字段文案 key</b>（{@code validate.field.username} 这类），
	 * 先解析成译文再填进 {@code {0}}；模板 key 以 {@code "@"} 开头表示需要走国际化。
	 *
	 * @param key  错误消息 key
	 * @param args 错误消息参数（第一个是字段文案 key）
	 * @return 解析后的消息
	 */
	public static String resolveError(String key, Object... args) {
		if (args != null && args.length > 0 && args[0] instanceof CharSequence labelKey && !labelKey.isEmpty()) {
			// label 是 key 不是译文：类型上分得开，不需要「像不像 key」的启发式判断
			args[0] = I18N.resolve(labelKey.toString());
		}
		return resolveText(key, args);
	}

	/**
	 * 字段文案 key：{@code validate.field.<字段名>}。
	 * <p>
	 * 由字段名推导而不是让每个 {@code @Check} 手写一遍 —— 同一个字段名（username / password / phone）
	 * 在很多表单里含义相同，文案本来就该复用。
	 */
	public static String fieldLabelKey(String fieldName) {
		return FIELD_LABEL_PREFIX + fieldName;
	}

	/**
	 * 把 key 解析成文案：{@code "@"} 前缀走国际化，其余按 MessageFormat 模板处理。
	 * <p>
	 * 任何情况下都不抛异常 —— 这些文案最终会进 Hibernate 的约束违规模板，
	 * 从这里抛出去会被包成 {@code ValidationException}（HV000028）→ 500。
	 * <p>
	 * 走 {@link I18N#resolve} 而不是 {@code msg}：前者在 key 查不到时会记
	 * {@code youyu.i18n.missing{key}} 并把 key 原样返回，漏配能被指标抓到，而不是静默降级。
	 */
	private static String resolveText(String key, Object[] args) {
		if (key == null) {
			return null;
		}
		if (key.startsWith("@")) {
			return I18N.resolve(key.substring(1), args);
		}
		try {
			return MessageFormat.format(key, args);
		} catch (IllegalArgumentException e) {
			// 模板本身写坏（如 "{0" 未闭合）时退回原文，而不是让整次校验失败
			return key;
		}
	}

	/**
	 * 尝试解析错误 key
	 * <p>
	 * 如果 key 以 "@" 开头，则进行国际化解析；否则直接返回原值
	 *
	 * @param key 错误消息 key
	 * @return 解析后的消息或原值
	 */
	public static String tryResolveKey(String key) {
		if (key != null && key.startsWith("@")) {
			return resolveError(key, ArrayUtils.EMPTY_OBJECT_ARRAY);
		}
		return key;
	}

	/**
	 * 解析必填错误消息
	 * <p>
	 * 快捷方法，用于生成“XXX不能为空”的错误消息
	 *
	 * @param label 字段标签
	 * @return 错误消息
	 */
	public static String resolveRequiredError(String label) {
		return resolveError(required, label);
	}

}
