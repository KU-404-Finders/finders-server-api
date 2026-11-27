package com.finders.domain.notification;

import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.ChatMessageRepository;
import com.finders.domain.notification.NotificationWork.*;
import com.finders.domain.push.domain.PushPlatform;
import com.finders.domain.push.service.PushTargets;
import com.finders.external.push.FcmPushSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationWorkerTest {
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final NotificationStore store = mock(NotificationStore.class);
    private final PushTargets targets = mock(PushTargets.class);
    private final UserBlockService blocks = mock(UserBlockService.class);
    private final FcmPushSender sender = mock(FcmPushSender.class);
    private final NotificationWorker.Options options = new NotificationWorker.Options(2, 300, 5, 3);
    private final NotificationSettingsStore settings = mock(NotificationSettingsStore.class);
    private final NotificationWorker worker = new NotificationWorker(store, messages, targets, blocks, () -> sender, options, settings, (user, room) -> false);
    private final Event event = new Event(UUID.randomUUID(), UUID.randomUUID(), 1, 1L, 2L,
            10L, 20L, "새 채팅 메시지", "hello", NotificationKind.CHAT, null, null, null);

    private Delivery job(PushPlatform platform) {
        return new Delivery(UUID.randomUUID(), UUID.randomUUID(), 1, UUID.randomUUID(),
                1L, 2L, 10L, 20L, "새 채팅 메시지", "hello", 30L, "test-fid", platform,
                LocalDateTime.of(2026, 11, 4, 0, 0), NotificationKind.CHAT, null, null, null);
    }

    @org.junit.jupiter.api.BeforeEach void defaults() {
        when(settings.get(anyLong())).thenReturn(NotificationPreferences.DEFAULTS);
    }

    private void queue(Delivery job) {
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
        when(targets.isCurrent(job.target())).thenReturn(true);
        when(store.authorizeChatDelivery(job)).thenReturn(true);
    }

    @Test void inboxCreationDoesNotRequireFirebase() {
        when(store.claimEvent(5, 300)).thenReturn(Optional.of(event), Optional.empty());
        new NotificationWorker(store, messages, targets, blocks, () -> null, options, settings, (user, room) -> false).processEvents();
        verify(store).materialize(event);
        verifyNoInteractions(sender);
    }

    @Test void disabledPushDoesNotClaimOrConsumeDeliveryAttempts() {
        new NotificationWorker(store, messages, targets, blocks, () -> null, options, settings, (user, room) -> false).processDeliveries();
        verifyNoInteractions(store, targets, blocks, sender);
    }

    @Test void materializationFailureRecordsRetryAndContinuesBatch() {
        when(store.claimEvent(5, 300)).thenReturn(Optional.of(event), Optional.empty());
        when(store.materialize(event)).thenThrow(new IllegalStateException("test-only"));
        worker.processEvents();
        verify(store).failEvent(event, 5);
    }

    @Test void blockedEventNeverCreatesInboxOrDelivery() {
        when(store.claimEvent(5, 300)).thenReturn(Optional.of(event), Optional.empty());
        doThrow(new AccessDeniedException("blocked")).when(blocks).requireCommunicationAllowed(1L, 2L);
        worker.processEvents();
        verify(store).cancelEvent(event);
        verify(store, never()).materialize(any());
    }

    @ParameterizedTest @EnumSource(PushPlatform.class)
    void platformSpecificDeliveryPersistsSuccess(PushPlatform platform) {
        Delivery job = job(platform);
        queue(job);
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString())).thenReturn(FcmPushSender.SendResult.SENT);
        when(sender.sendIosChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong())).thenReturn(FcmPushSender.SendResult.SENT);
        when(messages.countUnreadForUser(job.recipientId())).thenReturn(7L);
        worker.processDeliveries();
        if (platform == PushPlatform.ANDROID) {
            verify(sender).sendChat("test-fid", job.recipientId(), 10L, 20L, "새 채팅 메시지", "hello");
            verify(sender, never()).sendIosChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong());
        } else {
            verify(sender).sendIosChat("test-fid", job.recipientId(), 10L, 20L, "새 채팅 메시지", "hello", 7L);
            verify(sender, never()).sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString());
        }
        verify(store).finishDelivery(job, Outcome.SENT);
    }

    @Test void changedDeviceRegistrationCancelsWithoutSending() {
        Delivery job = job(PushPlatform.ANDROID);
        queue(job);
        when(targets.isCurrent(job.target())).thenReturn(false);
        worker.processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verifyNoInteractions(sender);
    }

    @Test void expiredOwnershipNeverCallsFirebase() {
        Delivery job = job(PushPlatform.ANDROID);
        queue(job);
        when(store.authorizeChatDelivery(job)).thenReturn(false);
        worker.processDeliveries();
        verifyNoInteractions(sender);
    }

    @Test void blockAfterMaterializationCancelsDelivery() {
        Delivery job = job(PushPlatform.ANDROID);
        queue(job);
        doThrow(new AccessDeniedException("blocked")).when(blocks).requireCommunicationAllowed(1L, 2L);
        worker.processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verifyNoInteractions(sender);
    }

    @ParameterizedTest @EnumSource(FcmPushSender.SendResult.class)
    void recordsEachFirebaseOutcome(FcmPushSender.SendResult result) {
        Delivery job = job(PushPlatform.ANDROID);
        queue(job);
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString())).thenReturn(result);
        worker.processDeliveries();
        if (result == FcmPushSender.SendResult.RETRYABLE_FAILURE) verify(store).failDelivery(job, 3);
        else verify(store).finishDelivery(job, Outcome.valueOf(result.name()));
        verify(sender, times(1)).sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString());
    }

    @Test void exceptionOnOneDeviceDoesNotStopOtherDevices() {
        Delivery first = job(PushPlatform.ANDROID);
        Delivery second = job(PushPlatform.IOS);
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(first), Optional.of(second));
        when(targets.isCurrent(any())).thenReturn(true);
        when(store.authorizeChatDelivery(any())).thenReturn(true);
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString())).thenThrow(new IllegalStateException("test"));
        when(sender.sendIosChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString(), anyLong())).thenReturn(FcmPushSender.SendResult.SENT);
        worker.processDeliveries();
        verify(store).failDelivery(first, 3);
        verify(store).finishDelivery(second, Outcome.SENT);
    }

    @Test void watchingRoomCancelsPushBeforeDeliveryEligibilityCheck() {
        Delivery job = job(PushPlatform.ANDROID);
        queue(job);
        new NotificationWorker(store, messages, targets, blocks, () -> sender, options, settings,
                (user, room) -> user.equals(job.recipientId()) && room.equals(job.roomId())).processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verify(store, never()).authorizeChatDelivery(any());
        verifyNoInteractions(sender);
    }

    @Test void disabledChatPushCancelsDeliveryBeforeDeliveryEligibilityCheck() {
        Delivery job = job(PushPlatform.IOS);
        queue(job);
        var defaults = NotificationPreferences.DEFAULTS;
        when(settings.get(job.recipientId())).thenReturn(new NotificationPreferences(false, true, true,
                defaults.similarityThreshold(), defaults.quietHours()));
        worker.processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verify(store, never()).authorizeChatDelivery(any());
        verifyNoInteractions(sender);
    }

    private Delivery commentJob(PushPlatform platform) {
        return new Delivery(UUID.randomUUID(), UUID.randomUUID(), 1, UUID.randomUUID(),
                1L, 2L, null, null, "comment title", "hello", 30L, "test-fid", platform,
                LocalDateTime.of(2026, 11, 4, 0, 0), NotificationKind.COMMENT,
                com.finders.common.enums.PostType.LOST, 100L, 200L);
    }

    @ParameterizedTest @EnumSource(PushPlatform.class)
    void commentsUseTheirOwnPreferenceAndNeverCheckChatPresence(PushPlatform platform) {
        Delivery job = commentJob(platform);
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
        when(targets.isCurrent(job.target())).thenReturn(true);
        when(store.authorizeCommentDelivery(job)).thenReturn(true);
        var defaults = NotificationPreferences.DEFAULTS;
        when(settings.get(2L)).thenReturn(new NotificationPreferences(false, true, true,
                defaults.similarityThreshold(), defaults.quietHours()));
        when(sender.sendComment(anyString(), anyString(), anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(FcmPushSender.SendResult.SENT);
        when(sender.sendIosComment(anyString(), anyString(), anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(FcmPushSender.SendResult.SENT);
        java.util.function.BiPredicate<Long, Long> watcher = (user, room) -> {
            throw new AssertionError("Comments must not check chat presence");
        };
        new NotificationWorker(store, messages, targets, blocks, () -> sender, options, settings, watcher)
                .processDeliveries();
        if (platform == PushPlatform.ANDROID) {
            verify(sender).sendComment("test-fid", "LOST", 100L, 200L, "comment title", "hello");
        } else {
            verify(sender).sendIosComment("test-fid", "LOST", 100L, 200L, "comment title", "hello");
        }
        verify(store).finishDelivery(job, Outcome.SENT);
        verify(store, never()).authorizeChatDelivery(any());
        verifyNoInteractions(messages);
    }

    @Test void disabledCommentPreferenceCancelsWithoutSending() {
        Delivery job = commentJob(PushPlatform.IOS);
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
        when(targets.isCurrent(job.target())).thenReturn(true);
        var defaults = NotificationPreferences.DEFAULTS;
        when(settings.get(2L)).thenReturn(new NotificationPreferences(true, false, true,
                defaults.similarityThreshold(), defaults.quietHours()));
        worker.processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verifyNoInteractions(sender);
        verify(store, never()).authorizeCommentDelivery(any());
    }

    @Test void quietHoursCancelCommentWithoutSending() {
        Delivery job = commentJob(PushPlatform.ANDROID);
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
        when(targets.isCurrent(job.target())).thenReturn(true);
        var defaults = NotificationPreferences.DEFAULTS;
        java.time.LocalTime now = java.time.LocalTime.now(java.time.ZoneOffset.UTC).withNano(0);
        var quiet = new NotificationPreferences.QuietHours(true, now.minusHours(1), now.plusHours(1), "UTC");
        when(settings.get(2L)).thenReturn(new NotificationPreferences(true, true, true,
                defaults.similarityThreshold(), quiet));
        worker.processDeliveries();
        verify(store).finishDelivery(job, Outcome.CANCELLED);
        verifyNoInteractions(sender);
    }

    @ParameterizedTest @EnumSource(FcmPushSender.SendResult.class)
    void commentsRetainCleanupAndRetryPolicy(FcmPushSender.SendResult result) {
        Delivery job = commentJob(PushPlatform.ANDROID);
        when(store.claimDelivery(3, 300)).thenReturn(Optional.of(job), Optional.empty());
        when(targets.isCurrent(job.target())).thenReturn(true);
        when(store.authorizeCommentDelivery(job)).thenReturn(true);
        when(sender.sendComment(anyString(), anyString(), anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(result);
        worker.processDeliveries();
        if (result == FcmPushSender.SendResult.RETRYABLE_FAILURE) verify(store).failDelivery(job, 3);
        else verify(store).finishDelivery(job, Outcome.valueOf(result.name()));
    }

    @Test void rejectsInvalidWorkerLimits() {
        assertThatThrownBy(() -> new NotificationWorker.Options(0, 300, 5, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationWorker.Options(20, 0, 5, 3)).isInstanceOf(IllegalArgumentException.class);
    }
}
