package com.youyu.framework.context;

import java.io.Serializable;

import lombok.Getter;

/**
 * 值枚举代理
 * <p>
 * 用于将枚举的 value 与 label（国际化 code）统一包装，配合 {@link LabelI18nProxy} 使用。
 * <p>
 * 注意：枚举类内不要再声明 label 字段，否则若使用 Lombok {@code @Getter} 生成的
 * {@code getLabel()} 会覆盖 {@link LabelI18nProxy#getLabel()} 的国际化逻辑。
 *
 * @author LiuWei
 */
@Getter
public class ValueProxy<E extends Enum<E>, V extends Serializable> {

	private final E owner;
	private final V value;
	private final String label;

	public ValueProxy(E owner, V value, String label) {
		this.owner = owner;
		this.value = value;
		this.label = label;
	}

}
