package com.youyu.common.i18n;

import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ErrorCode;

/**
 * 业务规则断言：校验「业务规则是否满足」，失败抛 {@link BusinessFaultException}。
 * <p>
 * 全局处理器把这类异常映射为 <b>HTTP 200 + 业务码</b>：语义是「服务端状态不满足 / 规则没通过」，
 * 是业务在正常运转（轮数上限、编码重复、库存不足），不进 4xx 面板、不进告警。
 * 与 {@link AssertParam} 的分工见其类注释。
 * <p>
 * <b>只传 i18n key，不传已解析文案</b> —— 文案在出口处统一解析一次（见 {@link I18N#resolve}）。
 * 日志里因此是 key，可聚合、可做指标维度，也不受抛出线程的 Locale 影响。
 * <p>
 * 断言条件一律是<b>「通过」的谓词</b>：成立 = 校验通过继续走，不成立才抛。
 * 取不到就抛的场景（{@code Optional.orElseThrow}）直接 {@code orElseThrow(BusinessFaultException::of)}。
 * <p>
 * <b>需要明确的业务码时用 {@code XxxWithCode} 系列。</b>{@code assertTrue(cond, key)} 固定 code=400001，
 * 只覆盖「规则没满足」这一种语义；409001（乐观锁冲突）这类有标准语义的码必须显式给，
 * 否则进不了 {@code youyu_api_business_errors_total{code}} 的下钻。码从
 * {@link com.youyu.common.exception.ErrorCode} 里取，不能写字符串：
 * <pre>{@code
 * AssertBusiness.assertTrueWithCode(versionMatches, GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
 * AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);  // 状态已判定，无条件拒绝
 * }</pre>
 * <p>
 * 例外：<b>编译器需要「这里一定抛出」的位置保持 {@code throw} 原样</b> —— 例如 catch 块之后还要用
 * 在 try 里赋值的局部变量（{@code LoginApplicationService#refreshToken} 的 {@code claims}），
 * 换成 void 的 {@code failWithCode} 会报「变量可能未初始化」。
 */
public final class AssertBusiness {

    private AssertBusiness() {
    }

    public static void assertTrue(boolean result, String msgKey) {
        if (!result) {
            throw BusinessFaultException.of(msgKey);
        }
    }

    public static void assertTrue(boolean result, String msgKey, Object arg) {
        if (!result) {
            throw BusinessFaultException.of(msgKey, arg);
        }
    }

    public static void assertTrue(boolean result, String msgKey, Object... args) {
        if (!result) {
            throw BusinessFaultException.of(msgKey, args);
        }
    }

    public static void assertFalse(boolean result, String msgKey) {
        assertTrue(!result, msgKey);
    }

    public static void assertFalse(boolean result, String msgKey, Object arg) {
        assertTrue(!result, msgKey, arg);
    }

    public static void assertFalse(boolean result, String msgKey, Object... args) {
        assertTrue(!result, msgKey, args);
    }

    /** 断言通过时原样返回 obj，可链式使用；失败抛 {@link BusinessFaultException} */
    public static <T> T assertNotNull(T obj, String msgKey) {
        if (obj == null) {
            throw BusinessFaultException.of(msgKey);
        }
        return obj;
    }

    public static <T> T assertNotNull(T obj, String msgKey, Object arg) {
        if (obj == null) {
            throw BusinessFaultException.of(msgKey, arg);
        }
        return obj;
    }

    public static <T> T assertNotNull(T obj, String msgKey, Object... args) {
        if (obj == null) {
            throw BusinessFaultException.of(msgKey, args);
        }
        return obj;
    }

    // ==================== 带业务码 ====================

    /**
     * 对象为空抛 {@code BusinessFaultException.withKey(code, msgKey)}，通过时原样返回 obj。
     * 用于「XX 不存在」这类走标准码（如 {@code RESOURCE_NOT_FOUND}）的场景。
     */
    public static <T> T assertNotNullWithCode(T obj, ErrorCode code, String msgKey, Object... args) {
        if (obj == null) {
            throw BusinessFaultException.withKey(code, msgKey, args);
        }
        return obj;
    }

    /** 条件不成立抛 {@code BusinessFaultException.withKey(code, msgKey)}，用于 409001 这类有标准语义的码 */
    public static void assertTrueWithCode(boolean result, ErrorCode code, String msgKey) {
        if (!result) {
            throw BusinessFaultException.withKey(code, msgKey);
        }
    }

    public static void assertTrueWithCode(boolean result, ErrorCode code, String msgKey, Object... args) {
        if (!result) {
            throw BusinessFaultException.withKey(code, msgKey, args);
        }
    }

    public static void assertFalseWithCode(boolean result, ErrorCode code, String msgKey) {
        assertTrueWithCode(!result, code, msgKey);
    }

    public static void assertFalseWithCode(boolean result, ErrorCode code, String msgKey, Object... args) {
        assertTrueWithCode(!result, code, msgKey, args);
    }

    /**
     * 无条件失败：替代 {@code throw BusinessFaultException.withKey(code, key)}。
     * <p>
     * 业务码必填是刻意的 —— 强制作者想一次「这条失败前端该按什么分支处理」。
     */
    public static void failWithCode(ErrorCode code, String msgKey, Object... args) {
        throw BusinessFaultException.withKey(code, msgKey, args);
    }
}
