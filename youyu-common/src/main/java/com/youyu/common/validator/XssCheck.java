package com.youyu.common.validator;

import java.lang.annotation.*;

import com.youyu.common.util.XssCleaner;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * 富文本 XSS 校验注解（字段级）
 * <p>
 * 标注在「富文本字段」上（如商品详情、公告、评论内容等会 {@code v-html} 渲染的字段），
 * 结合 {@code @CheckForm} + {@code @Check} 校验体系使用：校验时用 {@link XssCleaner#isDirty(String)}
 * 判断该字段是否含危险内容（{@code <script>}、{@code on*} 事件属性、{@code javascript:} 协议等），
 * 命中即校验失败、拦截拒绝，而非静默清洗。
 * <p>
 * <b>为什么只校验、不自动清洗</b>：普通字段（手机号、金额、ID）不含 HTML，不应被 jsoup 清洗；
 * 只有富文本字段才需要 XSS 防护。清洗会改写字段值，属于「静默篡改用户输入」，而拦截拒绝能让
 * 用户明确感知并自行修正，安全语义更清晰。本注解只负责「拦截非法输入」，若富文本需保留安全标签，
 * 应在 {@link Form#preHandle()} 前置处理或服务端存储时调用 {@link XssCleaner#clean(String)} 清洗后再落库。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @CheckForm(label = "商品发布")
 * public class ProductPublishForm implements Form {
 *     @Check(value = "商品详情", required = true)
 *     @XssCheck
 *     private String detail;  // 富文本字段，命中 XSS 直接拒绝
 * }
 * }</pre>
 *
 * @see XssCleaner XSS 清洗工具类
 * @see Rule 验证规则元注解
 * @since 1.0
 */
@Target({ METHOD, FIELD, ANNOTATION_TYPE, CONSTRUCTOR, PARAMETER, TYPE_USE })
@Retention(RUNTIME)
@Documented
@Rule(XssCheck.XssCheckValidator.class)
public @interface XssCheck {

	/**
	 * 是否使用宽松白名单（含 {@code <img>} 图片）判定。
	 * <p>
	 * false（默认）：用 {@link XssCleaner#isDirty(String)} 默认白名单判定；
	 * true：需支持图片的富文本场景，用宽松白名单判定（允许 img 的 http/https 协议）。
	 *
	 * @return 是否宽松判定
	 */
	boolean relaxed() default false;

	/**
	 * XSS 校验器
	 * <p>
	 * 通过 {@link XssCleaner#isDirty(String)} 判断字段值清洗前后是否变化，
	 * 变化即说明含危险内容，返回错误消息使校验失败（拦截拒绝）。
	 */
	class XssCheckValidator extends AbstractRuleValidator<XssCheck, String> {

		protected XssCheck rule;

		@Override
		public void init(XssCheck rule) {
			this.rule = rule;
		}

		@Override
		protected String validateInternal(String val, ValidateContext context) {
			if (rule.relaxed()) {
				return XssCleaner.isDirtyRelaxed(val) ? ValidateError.xss_invalid : null;
			}
			return XssCleaner.isDirty(val) ? ValidateError.xss_invalid : null;
		}

		@Override
		public int getOrder() {
			return ORDER_DEFAULT;
		}

	}

}
