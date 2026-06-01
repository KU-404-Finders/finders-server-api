package com.finders.common.exception;

/**
 * SMTP/메일 인프라 계층에서 발생한 예외를 표현합니다.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
