package com.youyu.common.i18n;

import static org.junit.Assert.assertEquals;

import java.util.Locale;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

/**
 * 占位符参数约定：{@code I18N} 原样把参数交给 {@code MessageFormat}，不做任何类型转换。
 * <p>
 * 钉这条是因为这里曾经把 {@link Number} 统一 {@code toString} 一次：{@code {0,number,#}} 会因
 * 「参数已是字符串」格式化失败、{@code I18N.msg} 静默返回 code。恢复框架默认行为后，带类型的
 * 占位符能正常用；代价是 {@code {0}} 配 Number 会带千分位（系统默认，不再由这里兜）。
 */
public class I18NArgsTest {

	@Before
	public void setUp() {
		StaticMessageSource messageSource = new StaticMessageSource();
		messageSource.addMessage("test.count", Locale.SIMPLIFIED_CHINESE, "共 {0,number,#,##0} 条");
		messageSource.addMessage("test.id", Locale.SIMPLIFIED_CHINESE, "编号 {0}");
		messageSource.setUseCodeAsDefaultMessage(true);
		I18N.messageSource = messageSource;
		I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
	}

	@After
	public void tearDown() {
		I18N.messageSource = null;
		I18N.localeSupplier = LocaleContextHolder::getLocale;
	}

	@Test
	public void numberArgKeepsTypedPlaceholder() {
		assertEquals("共 1,234 条", I18N.msg("test.count", 1234));
	}

	@Test
	public void numberArgIsNotStringified() {
		// 系统默认：{0} 配 Number 走 NumberFormat，带分组符号；要原样输出请调用方先转成字符串
		assertEquals("编号 999,999", I18N.msg("test.id", 999999));
	}
}