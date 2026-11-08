package com.finders.app.auth.service;

import com.finders.domain.user.service.PasswordResetCompleted;
import com.finders.domain.user.service.PasswordResetRequested;
import com.finders.domain.user.service.PasswordResetService;
import com.finders.external.email.service.EmailService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
public class PasswordResetMailListener {
    private final PasswordResetService resets;
    private final EmailService email;
    private final TaskExecutor executor;

    public PasswordResetMailListener(PasswordResetService resets, EmailService email,
                                    @Qualifier("passwordResetMailExecutor") TaskExecutor executor) {
        this.resets = resets;
        this.email = email;
        this.executor = executor;
    }

    @Async("passwordResetMailExecutor")
    @EventListener
    public void requested(PasswordResetRequested event) {
        try {
            resets.deliverCode(event);
        } catch (RuntimeException exception) {
            // 메일·Redis 예외의 원문이나 이벤트에 포함된 개인정보/인증값은 기록하지 않는다.
            log.error("비밀번호 재설정 인증메일 처리 실패 type={}", exception.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void completed(PasswordResetCompleted event) {
        try {
            executor.execute(() -> {
                try {
                    email.sendPasswordResetCompleted(event.email());
                } catch (RuntimeException exception) {
                    log.error("비밀번호 변경 알림 발송 실패 type={}", exception.getClass().getSimpleName());
                }
            });
        } catch (TaskRejectedException exception) {
            // DB 커밋 후 알림 실패를 비밀번호 변경 실패로 응답하면 안 된다.
            log.error("비밀번호 변경 알림 대기열 초과");
        }
    }
}
