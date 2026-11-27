package com.finders.app.push;

import com.finders.domain.chat.ChatMessageSent;
import com.finders.domain.block.UserBlockService;
import com.finders.domain.push.service.PushTargets;
import com.finders.external.push.FcmPushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.ScheduledFuture;

import static com.finders.external.push.FcmPushSender.SendResult.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(ChatPushListenerTest.Config.class)
@TestPropertySource(properties = "push.enabled=true")
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ChatPushListenerTest {
    @Configuration
    @org.springframework.transaction.annotation.EnableTransactionManagement
    @Import(ChatPushListener.class)
    static class Config {
        @Bean PushTargets targets() { return mock(PushTargets.class); }
        @Bean FcmPushSender sender() { return mock(FcmPushSender.class); }
        @Bean UserBlockService blocks() { return mock(UserBlockService.class); }
        @Bean TaskScheduler chatPushScheduler() { return mock(TaskScheduler.class); }
        @Bean PlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                protected Object doGetTransaction() { return new Object(); }
                protected void doBegin(Object tx, TransactionDefinition definition) {}
                protected void doCommit(DefaultTransactionStatus status) {}
                protected void doRollback(DefaultTransactionStatus status) {}
            };
        }
    }

    @Autowired PushTargets targets;
    @Autowired FcmPushSender sender;
    @Autowired UserBlockService blocks;
    @Autowired TaskScheduler scheduler;
    @Autowired ChatPushListener listener;
    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager transactions;
    private final List<Runnable> jobs = new ArrayList<>();
    private final List<Instant> times = new ArrayList<>();
    private final ChatMessageSent event = new ChatMessageSent(10L, 20L, 1L, 2L, "hello", 5L);
    private final PushTargets.Target target = new PushTargets.Target(3L, 2L, "test-fid", LocalDateTime.now(), com.finders.domain.push.domain.PushPlatform.ANDROID);

    @BeforeEach void setup() {
        reset(targets, sender, scheduler, blocks);
        jobs.clear();
        times.clear();
        when(targets.forUser(2L)).thenReturn(List.of(target));
        when(targets.isCurrent(target)).thenReturn(true);
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(SENT);
        when(scheduler.schedule(any(Runnable.class), any(Instant.class))).thenAnswer(invocation -> {
            jobs.add(invocation.getArgument(0));
            times.add(invocation.getArgument(1));
            return mock(ScheduledFuture.class);
        });
    }

    private void next() { jobs.removeFirst().run(); }
    private void start() { listener.onMessage(event); next(); }

    @Test void dispatchesOnlyAfterCommitAndDoesNotSendOnPublishingThread() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            events.publishEvent(event);
            verifyNoInteractions(scheduler);
        });
        assertThat(jobs).hasSize(1);
        verifyNoInteractions(sender);
        next();
        next();
        verify(sender).sendChat("test-fid", 2L, 20L, 10L, "hello");
    }

    @Test void rollbackAndEventsOutsideTransactionDoNotSchedule() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            events.publishEvent(event);
            status.setRollbackOnly();
        });
        events.publishEvent(event);
        verifyNoInteractions(scheduler, sender);
    }

    @Test void failureOfOneDeviceDoesNotPreventOthers() {
        var second = new PushTargets.Target(4L, 2L, "second", target.updatedAt(), com.finders.domain.push.domain.PushPlatform.ANDROID);
        when(targets.forUser(2L)).thenReturn(List.of(target, second));
        when(targets.isCurrent(second)).thenReturn(true);
        when(sender.sendChat(eq("test-fid"), anyLong(), anyLong(), anyLong(), anyString()))
                .thenThrow(new IllegalStateException("simulated"));
        start();
        next();
        next();
        verify(sender).sendChat("second", 2L, 20L, 10L, "hello");
    }

    @Test void unregisteredDeviceUsesConditionalCleanup() {
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(UNREGISTERED);
        start(); next();
        verify(targets).removeUnregistered(target);
        assertThat(jobs).isEmpty();
    }

    @Test void transientFailuresUseDelayedRetriesAndStopAtThreeAttempts() {
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(RETRYABLE_FAILURE);
        start();
        Instant before = Instant.now();
        next();
        assertThat(times.getLast()).isAfterOrEqualTo(before.plusSeconds(60));
        before = Instant.now();
        next();
        assertThat(times.getLast()).isAfterOrEqualTo(before.plusSeconds(120));
        next();
        verify(sender, times(3)).sendChat("test-fid", 2L, 20L, 10L, "hello");
        assertThat(jobs).isEmpty();
    }

    @Test void changedRegistrationCancelsPendingRetry() {
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(RETRYABLE_FAILURE);
        start(); next();
        when(targets.isCurrent(target)).thenReturn(false);
        next();
        verify(sender, times(1)).sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString());
        verify(targets, never()).removeUnregistered(any());
    }

    @Test void permanentFailureDoesNotRetryOrDelete() {
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(REJECTED);
        start(); next();
        verify(targets, never()).removeUnregistered(any());
        assertThat(jobs).isEmpty();
    }

    @Test void queueIsBoundedAndSlotsAreReleased() {
        for (int i = 0; i < 101; i++) listener.onMessage(event);
        assertThat(jobs).hasSize(100);
        when(targets.forUser(2L)).thenReturn(List.of());
        next();
        listener.onMessage(event);
        assertThat(jobs).hasSize(100);
    }

    @Test void schedulerRejectionDoesNotEscapeCommittedOperationOrLeakCapacity() {
        when(scheduler.schedule(any(Runnable.class), any(Instant.class)))
                .thenThrow(new java.util.concurrent.RejectedExecutionException());
        for (int i = 0; i < 101; i++) {
            assertThatCode(() -> listener.onMessage(event)).doesNotThrowAnyException();
        }
        verify(scheduler, times(101)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test void realSchedulerRunsSlowDeliveryOffPublishingThread() throws Exception {
        var realScheduler = new ChatPushConfig().chatPushScheduler();
        realScheduler.initialize();
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var worker = new java.util.concurrent.atomic.AtomicReference<Thread>();
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenAnswer(invocation -> {
            worker.set(Thread.currentThread());
            started.countDown();
            release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return SENT;
        });
        try {
            var asynchronous = new ChatPushListener(targets, sender, realScheduler, blocks);
            asynchronous.onMessage(event);
            assertThat(started.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(worker.get()).isNotEqualTo(Thread.currentThread());
        } finally {
            release.countDown();
            realScheduler.shutdown();
        }
    }

    @Test void disabledPushStartsWithoutFirebaseCredentialsOrDeliveryDependencies() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                    new org.springframework.core.env.MapPropertySource("disabled",
                            Map.of("push.enabled", "false")));
            context.register(ChatPushConfig.class, ChatPushListener.class,
                    com.finders.external.push.FirebasePushConfig.class, FcmPushSender.class);
            context.refresh();
            assertThat(context.getBeansOfType(ChatPushListener.class)).isEmpty();
            assertThat(context.getBeansOfType(FcmPushSender.class)).isEmpty();
            assertThat(context.containsBean("chatPushScheduler")).isFalse();
            assertThat(context.containsBean("findersFirebaseApp")).isFalse();
        }
    }

    @Test void blockingAfterMessageCommitSuppressesDelivery() {
        start();
        doThrow(new org.springframework.security.access.AccessDeniedException("blocked"))
                .when(blocks).requireCommunicationAllowed(1L, 2L);
        next();
        verifyNoInteractions(sender);
        assertThat(jobs).isEmpty();
    }

    @Test void blockingDuringRetryDelayCancelsRetry() {
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString())).thenReturn(RETRYABLE_FAILURE);
        start(); next();
        doThrow(new org.springframework.security.access.AccessDeniedException("blocked"))
                .when(blocks).requireCommunicationAllowed(1L, 2L);
        next();
        verify(sender, times(1)).sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString());
        assertThat(jobs).isEmpty();
    }

    @Test void mixedDevicesUsePlatformSpecificSenders() {
        var ios = new PushTargets.Target(4L, 2L, "ios-fid", target.updatedAt(),
                com.finders.domain.push.domain.PushPlatform.IOS);
        when(targets.forUser(2L)).thenReturn(List.of(target, ios));
        when(targets.isCurrent(ios)).thenReturn(true);
        when(sender.sendIosChat("ios-fid", 2L, 20L, 10L, "hello", 5L)).thenReturn(SENT);
        start(); next(); next();
        verify(sender).sendChat("test-fid", 2L, 20L, 10L, "hello");
        verify(sender).sendIosChat("ios-fid", 2L, 20L, 10L, "hello", 5L);
    }

    @Test void iosRetryUsesIosSenderAndCleansUpOnlyItsTarget() {
        var ios = new PushTargets.Target(4L, 2L, "ios-fid", target.updatedAt(),
                com.finders.domain.push.domain.PushPlatform.IOS);
        when(targets.forUser(2L)).thenReturn(List.of(ios));
        when(targets.isCurrent(ios)).thenReturn(true);
        when(sender.sendIosChat("ios-fid", 2L, 20L, 10L, "hello", 5L))
                .thenReturn(RETRYABLE_FAILURE, UNREGISTERED);
        start(); next(); next();
        verify(sender, times(2)).sendIosChat("ios-fid", 2L, 20L, 10L, "hello", 5L);
        verify(sender, never()).sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString());
        verify(targets).removeUnregistered(ios);
        assertThat(jobs).isEmpty();
    }
}
