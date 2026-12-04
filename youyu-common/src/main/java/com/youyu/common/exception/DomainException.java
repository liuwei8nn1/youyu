package com.youyu.common.exception;

import lombok.Getter;

@Getter
public class DomainException extends RuntimeException {

    private final String code;

    public DomainException(String message) {
        super(message);
        this.code = "400";
    }

    public DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 保留原始异常链：业务异常包装底层失败（如远程调用、SQL）时用，便于排查根因。
     */
    public DomainException(String message, Throwable cause) {
        super(message, cause);
        this.code = "400";
    }
}
