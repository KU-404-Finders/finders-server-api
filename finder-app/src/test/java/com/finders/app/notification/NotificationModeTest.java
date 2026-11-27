package com.finders.app.notification;

import com.finders.app.push.*;
import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.ChatMessageRepository;
import com.finders.domain.notification.*;
import com.finders.domain.notification.NotificationWork.Delivery;
import com.finders.domain.push.domain.PushPlatform;
import com.finders.domain.push.service.PushTargets;
import com.finders.external.push.FcmPushSender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.*;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationModeTest {
    @Configuration
    @EnableTransactionManagement
    @Import({NotificationQueueConfig.class, ChatPushConfig.class, ChatPushListener.class})
    static class Config {
        @Bean NotificationSettingsStore settings() {
            var store = mock(NotificationSettingsStore.class);
            when(store.get(anyLong())).thenReturn(NotificationPreferences.DEFAULTS);
            return store;
        }
        @Bean com.finders.external.redis.service.ChatPresence presence() {
            return mock(com.finders.external.redis.service.ChatPresence.class);
        }
        @Bean NotificationStore store() { return mock(NotificationStore.class); }
        @Bean ChatMessageRepository messages() { return mock(ChatMessageRepository.class); }
        @Bean PushTargets targets() { return mock(PushTargets.class); }
        @Bean UserBlockService blocks() { return mock(UserBlockService.class); }
        @Bean NotificationSchemaBootstrap.NotificationSchemaReady schema() {
            return new NotificationSchemaBootstrap.NotificationSchemaReady();
        }
        @Bean @ConditionalOnProperty(name = "push.enabled", havingValue = "true")
        FcmPushSender sender() { return mock(FcmPushSender.class); }
        @Bean DataSourceTransactionManager transactionManager() throws Exception {
            DataSource source = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            when(source.getConnection()).thenReturn(connection);
            when(connection.getAutoCommit()).thenReturn(true);
            return new DataSourceTransactionManager(source);
        }
    }

    private AnnotationConfigApplicationContext context(boolean durable, boolean push) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("mode", Map.of(
                "notifications.enabled", durable, "push.enabled", push,
                "notifications.initial-delay-ms", "3600000")));
        context.register(Config.class);
        context.refresh();
        return context;
    }

    @Test void durableModeDisablesBothLegacyListenerAndLegacyScheduler() {
        try (var context = context(true, true)) {
            assertThat(context.getBeansOfType(ChatNotificationRecorder.class)).hasSize(1);
            assertThat(context.getBeansOfType(CommentNotificationRecorder.class)).hasSize(1);
            assertThat(context.getBeansOfType(NotificationWorker.class)).hasSize(1);
            assertThat(context.getBeansOfType(ChatPushListener.class)).isEmpty();
            assertThat(context.containsBean("chatPushScheduler")).isFalse();
        }
    }

    @Test void legacyModeRetainsExistingDeliveryWithoutNewRecorder() {
        try (var context = context(false, true)) {
            assertThat(context.getBeansOfType(ChatPushListener.class)).hasSize(1);
            assertThat(context.getBeansOfType(ChatNotificationRecorder.class)).isEmpty();
            assertThat(context.getBeansOfType(CommentNotificationRecorder.class)).isEmpty();
            assertThat(context.getBeansOfType(NotificationWorker.class)).isEmpty();
        }
    }

    @Test void durableInboxDoesNotRequireFirebaseCredentialsOrSender() {
        try (var context = context(true, false)) {
            assertThat(context.getBeansOfType(ChatNotificationRecorder.class)).hasSize(1);
            assertThat(context.getBeansOfType(CommentNotificationRecorder.class)).hasSize(1);
            assertThat(context.getBeansOfType(FcmPushSender.class)).isEmpty();
            context.getBean(NotificationWorker.class).processDeliveries();
            verifyNoInteractions(context.getBean(NotificationStore.class));
        }
    }

    @Test void firebaseSendSuspendsAnyCallingTransaction() {
        try (var context = context(true, true)) {
            NotificationStore store = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(
                    context.getBean(NotificationStore.class));
            PushTargets targets = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(
                    context.getBean(PushTargets.class));
            FcmPushSender sender = context.getBean(FcmPushSender.class);
            var job = new Delivery(UUID.randomUUID(), UUID.randomUUID(), 1, UUID.randomUUID(),
                    1L, 2L, 10L, 20L, "title", "body", 30L, "test-fid", PushPlatform.ANDROID,
                    LocalDateTime.of(2026, 11, 4, 0, 0), NotificationKind.CHAT, null, null, null);
            when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
            when(targets.isCurrent(job.target())).thenReturn(true);
            when(store.authorizeChatDelivery(job)).thenReturn(true);
            when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString())).thenAnswer(invocation -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                return FcmPushSender.SendResult.SENT;
            });
            var tx = new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
            tx.executeWithoutResult(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                context.getBean(NotificationWorker.class).processDeliveries();
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            });
            verify(sender).sendChat("test-fid", 2L, 10L, 20L, "title", "body");
        }
    }
}
