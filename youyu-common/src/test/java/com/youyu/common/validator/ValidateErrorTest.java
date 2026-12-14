package com.youyu.common.validator;

import java.util.Locale;
import java.util.function.Supplier;

import com.youyu.common.i18n.I18N;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import static org.junit.Assert.assertEquals;

/**
 * 表单校验文案解析测试
 * <p>
 * 盯两类回归：
 * 1. {@code msg(key, 单个 String)} 又命中「默认文案」重载 —— 参数被吞、{@code {0}} 原样输出且不报错
 * 2. 校验器里解析不到 key 时抛异常 —— 异常从 {@code isValid} 逃出去会被 Hibernate 包成
 * {@code ValidationException}（HV000028）→ 500
 */
public class ValidateErrorTest {

    private MessageSource original;
    private Supplier<Locale> originalLocaleSupplier;

    @Before
    public void setUp() {
        original = I18N.messageSource;
        originalLocaleSupplier = I18N.localeSupplier;
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("base");
        // 与 Spring Boot 默认一致：key 不存在时抛 NoSuchMessageException，由 I18N 兜底
        source.setUseCodeAsDefaultMessage(false);
        source.setDefaultEncoding("UTF-8");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @After
    public void tearDown() {
        I18N.messageSource = original;
        I18N.localeSupplier = originalLocaleSupplier;
    }

    @Test
    public void singleStringArgumentIsFormattedNotSwallowed() {
        assertEquals("用户名不能为空", I18N.msg("validate.required", "用户名"));
    }

    @Test
    public void requiredMessageUsesFieldLabel() {
        // 标签是 key 不是译文：validate.field.username → 用户名
        assertEquals("用户名不能为空", ValidateError.resolveRequiredError(ValidateError.fieldLabelKey("username")));
    }

    @Test
    public void rangeMessageFormatsBoundary() {
        assertEquals("用户名不能大于100",
                new ValidateError(ValidateError.range_le_max_invalid, ValidateError.fieldLabelKey("username"), 100).get());
    }

    @Test
    public void nowSentinelResolves() {
        assertEquals("现在", ValidateError.tryResolveKey(ValidateError.now));
    }

    @Test
    public void missingKeyFallsBackToKeyWithoutPrefix() {
        // I18N 返回 code 本身，ValidateError 不再带 "@" 前缀，便于上层兜底成通用文案
        assertEquals("validate.not.exists", ValidateError.resolveError("@validate.not.exists"));
    }

    @Test
    public void msgOrDefaultFallsBackToDefault() {
        assertEquals("兜底文案", I18N.msgOrDefault("validate.not.exists", "兜底文案"));
    }

    @Test
    public void msgDoesNotThrowWithoutMessageSource() {
        I18N.messageSource = null;
        assertEquals("any.key", I18N.msg("any.key"));
    }

}
