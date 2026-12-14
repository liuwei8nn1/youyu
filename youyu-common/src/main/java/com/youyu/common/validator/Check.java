package com.youyu.common.validator;

import java.lang.annotation.*;

/**
 * 字段检查注解：声明字段<b>是否参与校验</b>，以及它的<b>文案 key</b>。
 * <p>
 * <b>不是必须的</b>：字段只要带了任意规则注解（{@link NotEmpty} / {@link Size} / {@link Email} ...），
 * 就自动参与校验。本注解只在需要覆盖默认值时写：
 * <ul>
 *   <li>{@link #required()} = {@code false}：允许为空（默认必填）；</li>
 *   <li>{@link #key()}：字段文案换一个 key（默认 {@code validate.field.<字段名>}）。</li>
 * </ul>
 * <p>
 * <b>以前这里是中文 label（{@code @Check("用户名")}），是这套框架唯一违反国际化规范的地方</b>：
 * 英文 locale 下 {@code validate.required={0} is required} 会拼出「用户名 is required」。
 * 现在文案完全由 key 决定，中英文都走 {@code base.properties} / {@code base_zh_CN.properties}。
 * <p>
 * 使用示例：
 * <pre>{@code
 * // 文案取 validate.field.username，必填
 * @Check
 * @Size(min = 3, max = 50)
 * private String username;
 *
 * // 可选字段：手机号为空时不校验，非空才走 @Phone
 * @Check(required = false)
 * @Phone
 * private String phone;
 *
 * // 同名字段在不同表单里含义不同（"password" 在这里是"新密码"）
 * @Check(key = "validate.field.newPassword")
 * private String password;
 * }</pre>
 *
 * @see CheckForm 表单级注解（触发整个对象的校验）
 * @see ValidateError#fieldLabelKey(String) 字段文案 key 的推导规则
 * @since 1.0
 */
@Documented
@Target({ ElementType.FIELD, ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
public @interface Check {

	/**
	 * 字段文案的 i18n key。
	 * <p>
	 * 留空时按字段名推导：{@code validate.field.<字段名>}。
	 * 指向的文案会替换错误模板里的 {@code {0}}，例如
	 * {@code validate.required={0}不能为空} → 「用户名不能为空」/「Username is required」。
	 *
	 * @return 字段文案 key，空表示用字段名推导
	 */
	String key() default "";

	/**
	 * 是否必填
	 * <p>
	 * true: 字段不能为 null 或空串；false: 可以为空（非空时才继续走规则注解）
	 *
	 * @return 是否必填
	 */
	boolean required() default true;

}
