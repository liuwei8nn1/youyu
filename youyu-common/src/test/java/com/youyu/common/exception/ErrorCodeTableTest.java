package com.youyu.common.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 错误码表的护栏：反射扫 classpath 上所有 {@link ErrorCode} 实现类的枚举常量。
 * <p>
 * 扫的是运行时 classpath（{@code com.youyu} 包），所以哪个模块跑这条测试，就校验它看得见的那几张表 ——
 * 在 youyu-common 跑覆盖 {@code GenericErrorCode}；域码加进某个 api 模块后，应保证该模块（或包含它的 impl）
 * 的测试 classpath 能扫到它。
 * <p>
 * 盯三件事：
 * <ol>
 *   <li><b>code 全局唯一</b> —— 同一个码出现在两张表里，前端按码分支就会失准；</li>
 *   <li><b>httpStatus 合法</b> —— 100..599；</li>
 *   <li><b>msgKey / fault 非空且 msgKey 不是纯数字</b> —— 码不能当 key 传（{@link ErrorSpec} 构造期同样会拦）。</li>
 * </ol>
 */
public class ErrorCodeTableTest {

    private static final java.util.regex.Pattern PURE_DIGITS = java.util.regex.Pattern.compile("\\d+");

    @Test
    public void errorCodeTableIsWellFormed() throws Exception {
        Map<String, String> seen = new LinkedHashMap<>();
        int checked = 0;

        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(ErrorCode.class));
        for (BeanDefinition definition : scanner.findCandidateComponents("com.youyu")) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            assertTrue("ErrorCode 实现必须是枚举: " + type.getName(), type.isEnum());
            for (Object constant : type.getEnumConstants()) {
                ErrorCode errorCode = (ErrorCode) constant;
                String origin = type.getSimpleName() + "." + ((Enum<?>) constant).name();

                assertNotNull(origin + " code 为空", errorCode.code());
                assertFalse(origin + " code 为空白", errorCode.code().isBlank());
                assertNotNull(origin + " fault 为空", errorCode.fault());
                assertNotNull(origin + " msgKey 为空", errorCode.msgKey());
                assertFalse(origin + " msgKey 为空白", errorCode.msgKey().isBlank());
                assertFalse(origin + " msgKey 不能是纯数字: " + errorCode.msgKey(),
                        PURE_DIGITS.matcher(errorCode.msgKey()).matches());
                assertTrue(origin + " httpStatus 非法: " + errorCode.httpStatus(),
                        errorCode.httpStatus() >= 100 && errorCode.httpStatus() <= 599);

                String previous = seen.putIfAbsent(errorCode.code(), origin);
                assertTrue("错误码重复: code=" + errorCode.code() + " 同时出现在 " + previous + " 和 " + origin,
                        previous == null);
                checked++;
            }
        }

        // 兜底：扫描器什么都没扫到说明包名/classpath 变了，这条测试就变成了空转
        assertTrue("应至少扫描到 GenericErrorCode 的全部码", checked >= GenericErrorCode.values().length);
    }
}