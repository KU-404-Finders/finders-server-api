package com.finders.domain.user.service;

/** 비밀값을 포함하므로 이 이벤트의 toString을 로그에 기록하지 않는다. */
public record PasswordResetRequested(String email, String generation) {
    @Override
    public String toString() {
        return "PasswordResetRequested[REDACTED]";
    }
}
