package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 调用方违约：入参不合法、请求体畸形、契约对不上。
 * <p>
 * 对应 HTTP <b>400</b>。与 Spring 自身抛出的绑定类 400（{@code @Valid} 失败 / 缺参 / 类型不匹配 /
 * 请求体解析失败）是同一类语义，因此两者在监控上是同一条曲线 —— 不必再靠
 * {@code youyu.api.errors{type=validation}} 和 4xx 面板「心算相加」。
 * <p>
 * 用静态工厂而不是重载构造器：{@code (String msgKey, Object... args)} 与
 * {@code (String code, String msgKey, Object... args)} 并存时，调用点的重载解析会受可变参数影响，
 * 极易把 code 当 msgKey 静默传错。工厂方法名把「有没有业务码」写在签名上，读代码时不用数参数。
 */
public class ClientFaultException extends YouyuException {

    private ClientFaultException(ErrorSpec spec) {
        super(spec);
    }

    /** 入参不合法，body code 固定 400 */
    public static ClientFaultException of(String msgKey, Object... args) {
        return new ClientFaultException(ErrorSpec.of(Fault.CLIENT, Result.BAD_REQUEST, msgKey, args));
    }

    /** 入参不合法，但需要单独的业务码（前端要按码分支时） */
    public static ClientFaultException ofCode(String code, String msgKey, Object... args) {
        return new ClientFaultException(ErrorSpec.of(Fault.CLIENT, code, msgKey, args));
    }
}
