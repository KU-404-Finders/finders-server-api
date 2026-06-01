package com.finders.common.exception;

/**
 * Redis 접근/저장 과정에서 발생한 예외를 표현합니다.
 */
public class RedisOperationException extends RuntimeException {

    public RedisOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
