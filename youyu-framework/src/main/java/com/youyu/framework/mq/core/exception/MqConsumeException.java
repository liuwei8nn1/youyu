package com.youyu.framework.mq.core.exception;

public class MqConsumeException extends RuntimeException {
    public MqConsumeException(String message) {
        super(message);
    }
    public MqConsumeException(String message, Throwable cause) {
        super(message, cause);
    }
}
