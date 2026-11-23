package com.youyu.framework.security.encrypt;

/**
 * 响应 data 序列化器抽象：隔离响应加密逻辑与具体 JSON 序列化框架。
 * <p>
 * 实现由 {@code ConverterBackedDataJsonSerializer} 提供：完全通过 Spring 的
 * {@code HttpMessageConverter} 抽象接口工作（{@code canWrite} + {@code write} 到内存流），
 * 代码不出现任何具体序列化框架的类名。因此与明文响应的序列化规则天然一致（含日期格式、
 * 字段命名策略、定制配置等）；将来全局替换序列化框架（Jackson 3 / fastjson2 / 其它）时，
 * 本层及实现层均无需改动。
 */
@FunctionalInterface
public interface DataJsonSerializer {

	/** 将 data 序列化为 JSON 字符串 */
	String serialize(Object data);
}
