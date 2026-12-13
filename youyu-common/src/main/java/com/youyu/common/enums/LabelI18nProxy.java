package com.youyu.common.enums;

import java.util.Locale;

import com.youyu.common.i18n.I18N;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * 国际化值枚举接口
 * <p>
 * 实现该接口后，{@link #getLabel()} 将直接返回国际化后的文本（code 取自 {@link ValueProxy#getLabel()}）。
 * <p>
 * 用法示例：
 * <pre>
 * public enum OrderStatus implements LabelI18nProxy&lt;OrderStatus, Integer&gt; {
 *     PENDING(0, "order.status.pending"),
 *     PAID(1, "order.status.paid");
 *     private final ValueProxy&lt;OrderStatus, Integer&gt; proxy;
 *     OrderStatus(Integer value, String label) {
 *         this.proxy = new ValueProxy&lt;&gt;(this, value, label);
 *     }
 * }
 * </pre>
 * 约定：枚举类内不要声明 label 字段，否则 Lombok {@code @Getter} 生成的 {@code getLabel()}
 * 会覆盖本接口的国际化实现。
 * <p>
 * 放在 common：{@code *-api} 模块只允许依赖 common，需要 i18n label 的 api 枚举可直接实现，
 * 不必在 api 里重复一份等价逻辑。
 *
 * @author LiuWei
 * @since 2026/8/11
 */
public interface LabelI18nProxy<E extends Enum<E>, V extends java.io.Serializable> extends ValueEnum<E, V> {

	/**
	 * 获取值代理（包含 value 与国际化 code）
	 *
	 * @return 值代理
	 */
	ValueProxy<E, V> getProxy();

	@Override
	default V getValue() {
		return getProxy().getValue();
	}

	@Override
	default String getLabel() {
		String code = getProxy().getLabel();
		return I18N.msgOrDefault(code, code);
	}

	default String getLabel(@NonNull Locale locale) {
		return I18N.msg(getProxy().getLabel(), locale);
	}

	static String label(@Nullable LabelI18nProxy<?, ?> t, @NonNull Locale locale) {
		return t == null ? null : t.getLabel(locale);
	}
}
