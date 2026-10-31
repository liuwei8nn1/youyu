package com.youyu.framework.model;

import java.io.Serializable;
import java.util.*;

import com.youyu.common.enums.ValueEnum;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.LabelI18nProxy;

/**
 * 枚举元数据项
 * <p>
 * 用于前端下拉、状态翻译等场景，避免前端硬编码枚举值。
 *
 * @param name  枚举常量名
 * @param value 枚举值（接口/数据库中的值）
 * @param label 展示文本
 * @author LiuWei
 * @since 2026/10/23
 */
public record EnumOption(String name, Serializable value, String label) {

	public static List<EnumOption> toOptions(List<ValueEnum<?, ?>> list, Locale locale) {
		ValueEnum<?, ?> first = list.getFirst();
		List<EnumOption> arr = new ArrayList<>(list.size());
		if(first instanceof LabelI18nProxy<?, ?>) {
			for (ValueEnum<?, ?> evValueEnum : list) {
				LabelI18nProxy labelI18nProxy = (LabelI18nProxy) evValueEnum;
				String label = I18N.msg(labelI18nProxy.getProxy().getLabel(), locale);
				arr.add(new EnumOption(((Enum<?>) evValueEnum).name(), labelI18nProxy.getValue(), label));
			}
		}else{
			for (ValueEnum<?, ?> evValueEnum : list) {
				String label = I18N.msg(evValueEnum.getLabel(), locale);
				arr.add(new EnumOption(((Enum<?>) evValueEnum).name(), evValueEnum.getValue(), label));

			}
		}
		return arr;
	}
}