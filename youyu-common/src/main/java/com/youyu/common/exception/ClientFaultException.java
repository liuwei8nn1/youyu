package com.youyu.common.exception;


/**
 * 调用方违约：入参不合法、请求体畸形、契约对不上。
 * <p>
 * 对应 HTTP <b>400</b>。与 Spring 自身抛出的绑定类 400（{@code @Valid} 失败 / 缺参 / 类型不匹配 /
 * 请求体解析失败）是同一类语义，因此两者在监控上是同一条曲线 —— 不必再靠
 * {@code youyu.api.errors{type=validation}} 和 4xx 面板「心算相加」。
 * <p>
 * 用静态工厂而不是重载构造器：{@code (String msgKey, Object... args)} 与
 * {@code (ErrorCode, String msgKey, Object... args)} 并存时，调用点的重载解析会受可变参数影响，
 * 极易把码当 msgKey 静默传错。工厂方法名把「有没有码表」写在签名上，读代码时不用数参数。
 * <p>
 * 只接受 {@code fault == Fault.CLIENT} 的码（含 405 / 413 / 415 这类协议级码，状态由码表那一行声明）。
 */
public class ClientFaultException extends YouyuException {

    private ClientFaultException(ErrorSpec spec) {
        super(spec);
    }

    /** 入参不合法，body code 固定 400，文案用调用点的 key */
    public static ClientFaultException of(String msgKey, Object... args) {
        return new ClientFaultException(ErrorSpec.withKey(GenericErrorCode.PARAM_INVALID, msgKey, args));
    }

    /** 入参不合法，码与文案都由码表给 */
    public static ClientFaultException of(ErrorCode errorCode, Object... args) {
        return new ClientFaultException(ErrorSpec.ofChecked(errorCode, Fault.CLIENT, args));
    }

    /** 入参不合法，码由码表给，文案用调用点的 key */
    public static ClientFaultException withKey(ErrorCode errorCode, String msgKey, Object... args) {
        return new ClientFaultException(ErrorSpec.withKeyChecked(errorCode, Fault.CLIENT, msgKey, args));
    }
}