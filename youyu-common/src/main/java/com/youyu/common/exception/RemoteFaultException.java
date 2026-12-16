package com.youyu.common.exception;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import org.jspecify.annotations.Nullable;

/**
 * 跨服务调用失败（Feign 下游 / 第三方）。
 * <ul>
 *   <li>{@link #passThrough}：下游业务失败原样透传（HTTP 200 + 业务码、第三方结构化失败）；</li>
 *   <li>{@link #serverFault}：本地化服务端故障（默认 500，特殊场景显式 503 / 504）。</li>
 * </ul>
 * 非 2xx / 超时默认由 starter 的全局 {@code FeignException} 处理器兜底为 500；
 * 调用点只处理 200 + 业务码，需要 503 / 504 或降级时自行 catch 后调用 {@link #serverFault}。
 */
public final class RemoteFaultException extends YouyuException {

    private RemoteFaultException(ErrorSpec spec, @Nullable Throwable cause) {
        super(spec, cause);
    }

    /** 200 + 业务码透传：码、文案、ext 原样返回。 */
    public static RemoteFaultException passThrough(@Nullable String code, @Nullable String message) {
        return passThrough(200, code, message, null, null);
    }

    /** 200 + 业务码透传，带结构化 ext。 */
    public static RemoteFaultException passThrough(@Nullable String code, @Nullable String message,
                                                   @Nullable Object ext) {
        return passThrough(200, code, message, ext, null);
    }

    /** 透传内部服务的 Result 失败 envelope；null 响应按服务端故障处理，成功 Result 属于调用方误用。 */
    public static RemoteFaultException passThrough(@Nullable Result<?> result) {
        if (result == null) {
            return serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (result.isSuccess()) {
            throw new IllegalArgumentException("成功 Result 不能作为远端失败透传");
        }
        return passThrough(result.getCode(), result.getMessage(), result.getExt());
    }

    /** 指定第三方 HTTP 状态的结构化失败透传；内部服务 Result envelope 应使用默认 200 重载。文案为空时退回 {@link #fallback}。 */
    public static RemoteFaultException passThrough(int httpStatus, @Nullable String code, @Nullable String message) {
        return passThrough(httpStatus, code, message, null, null);
    }

    /** 指定第三方 HTTP 状态的结构化失败透传，带 ext 与 cause；调用方不能把内部服务的 transport status 传入此重载。 */
    public static RemoteFaultException passThrough(int httpStatus, @Nullable String code, @Nullable String message,
                                                   @Nullable Object ext, @Nullable Throwable cause) {
        int status = requireValidStatus(httpStatus);
        if (status >= 200 && status < 300 && (code == null || code.isBlank() || Result.SUCCESS.equals(code))) {
            throw new IllegalArgumentException("2xx 失败透传必须提供非成功业务码: " + code);
        }
        Fault fault = faultOf(status);
        if (message == null || message.isBlank()) {
            return fallback(status, code, cause);
        }
        String safeCode = (code == null || code.isBlank()) ? String.valueOf(status) : code;
        return new RemoteFaultException(ErrorSpec.remote(fault, safeCode, message, ext, status), cause);
    }

    /**
     * 本地服务端故障：只接受 {@code Fault.SERVER} 码（{@code INTERNAL_ERROR} / {@code SERVICE_UNAVAILABLE} /
     * {@code GATEWAY_TIMEOUT}），文案走本地 {@link I18N}，不透传下游信息。
     */
    public static RemoteFaultException serverFault(ErrorCode errorCode, @Nullable Throwable cause) {
        if (errorCode == null) {
            throw new IllegalArgumentException("errorCode 不能为空");
        }
        return new RemoteFaultException(ErrorSpec.ofChecked(errorCode, Fault.SERVER), cause);
    }

    /** 无可用远端文案时按状态取本地码表文案兜底。 */
    public static RemoteFaultException fallback(int httpStatus, @Nullable String code, @Nullable Throwable cause) {
        int status = requireValidStatus(httpStatus);
        if (status >= 200 && status < 300 && Result.SUCCESS.equals(code)) {
            throw new IllegalArgumentException("成功码不能作为远端失败兜底码: " + code);
        }
        Fault fault = faultOf(status);
        ErrorCode modeled;
        if (status >= 200 && status < 300) {
            modeled = GenericErrorCode.BUSINESS_FAILED;
        } else {
            modeled = GenericErrorCode.ofHttpStatus(status);
        }
        String message;
        if (modeled != null) {
            message = modeled.message();
        } else if (fault == Fault.SERVER) {
            message = I18N.resolve(BaseI18nKey.COMMON_SERVER_ERROR);
        } else {
            message = I18N.resolve(BaseI18nKey.COMMON_INVALID_PARAM);
        }
        String safeCode;
        if (code != null && !code.isBlank()) {
            safeCode = code;
        } else if (modeled != null) {
            safeCode = modeled.code();
        } else {
            safeCode = String.valueOf(status);
        }
        return new RemoteFaultException(ErrorSpec.remote(fault, safeCode, message, null, status), cause);
    }

    /** 远端 HTTP 状态 → 责任归属：2xx → BUSINESS；401/403/429 各自映射；其他 4xx → CLIENT；其余 → SERVER。 */
    public static Fault faultOf(int httpStatus) {
        if (httpStatus >= 200 && httpStatus < 300) {
            return Fault.BUSINESS;
        }
        if (httpStatus == 401) {
            return Fault.UNAUTHORIZED;
        }
        if (httpStatus == 403) {
            return Fault.FORBIDDEN;
        }
        if (httpStatus == 429) {
            return Fault.RATE_LIMIT;
        }
        if (httpStatus >= 400 && httpStatus < 500) {
            return Fault.CLIENT;
        }
        return Fault.SERVER;
    }

    private static int requireValidStatus(int httpStatus) {
        if (httpStatus < 100 || httpStatus > 599) {
            throw new IllegalArgumentException("远端 HTTP 状态非法: " + httpStatus);
        }
        return httpStatus;
    }
}
