package com.youyu.common.i18n;

import com.youyu.common.exception.DomainException;
import com.youyu.common.exception.ErrorMessageException;

import java.util.function.Supplier;

/**
 * 业务规则断言：校验「业务规则是否满足」，失败抛 {@link com.youyu.common.exception.DomainException}。
 * <p>
 * 全局处理器把这类异常归一化为 <b>HTTP 200 + 业务码</b>，并记入 DOMAIN 指标——
 * 语义是「服务端状态触顶 / 规则没满足」，是业务在正常运转（轮数上限、编码重复、库存不足），
 * 不进 4xx 面板、不进告警。与 {@link AssertParam} 的分工见其类注释。
 * <p>
 * 断言条件一律是<b>「通过」的谓词</b>：条件成立 = 校验通过继续走；不成立才抛。
 * 取不到就抛的场景（Optional orElseThrow）不走断言，保持 {@code orElseThrow(() -> new DomainException(...))} 原样。
 */
public final class AssertBusiness {

    private AssertBusiness() {
    }

    public static void assertTrue(boolean result, String msgCode) {
        if (!result) {
            throw new DomainException(I18N.msg(msgCode));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object arg) {
        if (!result) {
            throw new DomainException(I18N.msg(msgCode, arg));
        }
    }

    public static void assertTrue(boolean result, String msgCode, Object... args) {
        if (!result) {
            throw new DomainException(I18N.msg(msgCode, args));
        }
    }

    public static void assertFalse(boolean result, String msgCode) {
        assertTrue(!result, msgCode);
    }

    public static void assertFalse(boolean result, String msgCode, Object arg) {
        assertTrue(!result, msgCode, arg);
    }

    public static void assertFalse(boolean result, String msgCode, Object... args) {
        assertTrue(!result, msgCode, args);
    }

    /** 断言通过时原样返回 obj，可链式使用；失败抛 DomainException */
    public static <T> T assertNotNull(T obj, String msgCode) {
        if (obj == null) {
            throw new DomainException(I18N.msg(msgCode));
        }
        return obj;
    }

    public static <T> T assertNotNull(T obj, String msgCode, Object arg) {
        if (obj == null) {
            throw new DomainException(I18N.msg(msgCode, arg));
        }
        return obj;
    }

    // ==================== NoTrace 系列 ====================
    // ErrorMessageException（无堆栈痕迹的业务异常）通道：失败文案照常返回给前端，
    // 但省掉栈回填，适合高频可预期的拒绝；body code 是通用 400001，不记 DOMAIN 明细指标。
    // 当前仓库暂无调用点，保留作为热路径的备用口径。

    public static void assertTrueNoTrace(boolean result, String msgCode) {
        if (!result) {
            throw new ErrorMessageException(I18N.msg(msgCode), false);
        }
    }

    public static void assertTrueNoTrace(boolean result, String msgCode, Object... args) {
        if (!result) {
            throw new ErrorMessageException(I18N.msg(msgCode, args), false);
        }
    }

    public static void assertTrueNoTrace(boolean result, Supplier<String> msgCode) {
        if (!result) {
            throw new ErrorMessageException(msgCode.get(), false);
        }
    }

    public static void assertFalseNoTrace(boolean result, String msgCode) {
        if (result) {
            throw new ErrorMessageException(I18N.msg(msgCode), false);
        }
    }

    public static void assertFalseNoTrace(boolean result, String msgCode, Object... args) {
        if (result) {
            throw new ErrorMessageException(I18N.msg(msgCode, args), false);
        }
    }
}
