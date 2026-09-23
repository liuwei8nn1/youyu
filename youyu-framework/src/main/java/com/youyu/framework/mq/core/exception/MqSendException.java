package com.youyu.framework.mq.core.exception;

public class MqSendException extends RuntimeException {
    public MqSendException(String message) {
        super(message);
    }
    public MqSendException(String message, Throwable cause) {
        super(message, cause);
    }
}
