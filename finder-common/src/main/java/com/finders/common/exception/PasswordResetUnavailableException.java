package com.finders.common.exception;

public class PasswordResetUnavailableException extends RuntimeException {
    public PasswordResetUnavailableException() {
        super("비밀번호 재설정을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
}
