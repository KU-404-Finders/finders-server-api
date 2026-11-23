package com.finders.app.notification;

import com.finders.app.embedding.FeatureSchemaBootstrap;
import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.ChatMessageRepository;
import com.finders.domain.notification.*;
import com.finders.domain.match.service.ItemMatchCalculator;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;
import com.finders.domain.push.service.PushTargets;
import com.finders.external.push.FcmPushSender;
import com.finders.external.redis.service.ChatPresence;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
public class NotificationQueueConfig {
    @Bean
    public ChatNotificationRecorder chatNotificationRecorder(NotificationStore store,
            NotificationSchemaBootstrap.NotificationSchemaReady schema) {
        return new ChatNotificationRecorder(store);
    }

    @Bean
    public CommentNotificationRecorder commentNotificationRecorder(NotificationStore store,
            NotificationSchemaBootstrap.NotificationSchemaReady schema) {
        return new CommentNotificationRecorder(store);
    }

    @Bean
    @ConditionalOnProperty(name = "finders.features.enabled", havingValue = "true")
    public MatchNotificationRecorder matchNotificationRecorder(JdbcClient jdbc, JsonMapper json,
            ItemMatchCalculator calculator, NotificationStore store,
            NotificationSchemaBootstrap.NotificationSchemaReady schema,
            FeatureSchemaBootstrap.FeatureSchemaReady featureSchema) {
        return new MatchNotificationRecorder(jdbc, json, calculator, store);
    }

    @Bean
    public NotificationWorker notificationWorker(NotificationStore store, ChatMessageRepository messages, PushTargets targets,
            UserBlockService blocks, ObjectProvider<FcmPushSender> sender,
            NotificationSettingsStore settings, ChatPresence presence,
            NotificationSchemaBootstrap.NotificationSchemaReady schema,
            @Value("${notifications.batch-size:20}") int batch,
            @Value("${notifications.lease-seconds:300}") int lease,
            @Value("${notifications.event-attempts:5}") int eventAttempts,
            @Value("${notifications.delivery-attempts:3}") int deliveryAttempts) {
        return new NotificationWorker(store, messages, targets, blocks, sender::getIfAvailable,
                new NotificationWorker.Options(batch, lease, eventAttempts, deliveryAttempts), settings, presence::watching);
    }

    @Bean
    public ThreadPoolTaskScheduler notificationTaskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("notification-db-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        return scheduler;
    }

    @Bean
    public QueuePoller notificationQueuePoller(NotificationWorker worker) { return new QueuePoller(worker); }

    @Slf4j
    public static class QueuePoller {
        private final NotificationWorker worker;
        public QueuePoller(NotificationWorker worker) { this.worker = worker; }

        @Scheduled(scheduler = "notificationTaskScheduler", fixedDelayString = "${notifications.poll-delay-ms:1000}",
                initialDelayString = "${notifications.initial-delay-ms:10000}")
        public void materialize() {
            try { worker.processEvents(); }
            catch (RuntimeException failure) {
                log.warn("알림 생성 폴링 실패 failureType={}", failure.getClass().getSimpleName());
            }
        }

        @Scheduled(scheduler = "notificationTaskScheduler", fixedDelayString = "${notifications.poll-delay-ms:1000}",
                initialDelayString = "${notifications.initial-delay-ms:10000}")
        public void deliver() {
            try { worker.processDeliveries(); }
            catch (RuntimeException failure) {
                log.warn("알림 발송 폴링 실패 failureType={}", failure.getClass().getSimpleName());
            }
        }
    }
}
