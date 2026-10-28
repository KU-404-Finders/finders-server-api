package com.finders.app.auth;

import com.finders.app.auth.service.PasswordResetMailListener;
import com.finders.domain.user.service.*;
import com.finders.external.email.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

class PasswordResetMailListenerTest {
    @Configuration
    @EnableAsync
    @Import(PasswordResetMailListener.class)
    static class Config {
        @Bean PasswordResetService resets() { return mock(PasswordResetService.class); }
        @Bean EmailService email() { return mock(EmailService.class); }
        @Bean ThreadPoolTaskExecutor passwordResetMailExecutor() {
            var executor = new ThreadPoolTaskExecutor();
            executor.setCorePoolSize(1);
            executor.setMaxPoolSize(1);
            executor.setQueueCapacity(0);
            return executor;
        }
    }

    @Test
    void requestReturnsWhileWorkerIsBlockedAndQueueSaturationIsObservable() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            PasswordResetService resets = context.getBean(PasswordResetService.class);
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            AtomicReference<Thread> worker = new AtomicReference<>();
            doAnswer(invocation -> {
                worker.set(Thread.currentThread());
                started.countDown();
                release.await(5, TimeUnit.SECONDS);
                return null;
            }).when(resets).deliverCode(org.mockito.ArgumentMatchers.any());
            try {
                context.publishEvent(new PasswordResetRequested("student@konkuk.ac.kr", "generation"));
                assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(worker.get()).isNotEqualTo(Thread.currentThread());
                assertThatThrownBy(() -> context.publishEvent(new PasswordResetRequested("other@konkuk.ac.kr", "generation")))
                        .isInstanceOf(TaskRejectedException.class);
            } finally {
                release.countDown();
            }
            await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> verify(resets).deliverCode(
                    new PasswordResetRequested("student@konkuk.ac.kr", "generation")));
        }
    }

    @Test
    void notificationFailureDoesNotTurnCommittedPasswordChangeIntoFailure() {
        EmailService email = mock(EmailService.class);
        doThrow(new IllegalStateException("smtp")).when(email).sendPasswordResetCompleted("student@konkuk.ac.kr");
        var listener = new PasswordResetMailListener(mock(PasswordResetService.class), email, new SyncTaskExecutor());
        assertThatCode(() -> listener.completed(new PasswordResetCompleted("student@konkuk.ac.kr"))).doesNotThrowAnyException();
        TaskExecutor rejected = task -> { throw new TaskRejectedException("full"); };
        var saturated = new PasswordResetMailListener(mock(PasswordResetService.class), email, rejected);
        assertThatCode(() -> saturated.completed(new PasswordResetCompleted("student@konkuk.ac.kr"))).doesNotThrowAnyException();
    }
}
