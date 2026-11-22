package com.youyu.framework.antishake.exception;

import com.youyu.common.exception.DomainException;
import com.youyu.common.model.Result;

/**
 * 防抖拦截异常
 * <p>
 * 继承 {@link DomainException}：由全局异常处理器按业务异常处理，
 * 返回 code=429、只记 warn 日志，不打印堆栈。
 */
public class AntiShakeException extends DomainException {

    public AntiShakeException(String message) {
        super(Result.TOO_MANY_REQUESTS, message);
    }
}
