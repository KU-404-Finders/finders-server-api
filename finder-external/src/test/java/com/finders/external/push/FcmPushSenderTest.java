package com.finders.external.push;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static com.finders.external.push.FcmPushSender.SendResult.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class FcmPushSenderTest {
    private final FirebaseMessaging messaging = mock(FirebaseMessaging.class);
    private final FcmPushSender sender = new FcmPushSender(messaging);

    @Test
    void sendsDataMessageToFidWithChatNavigationAndHighPriority() throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("test-message-id");

        assertThat(sender.sendChat("test-fid", 56L, 12L, 34L, "안녕하세요"))
                .isEqualTo(SENT);

        Message message = sentMessage();
        // SDK payload getters are package-private; inspect the captured transport model.
        assertThat(ReflectionTestUtils.getField(message, "fid")).isEqualTo("test-fid");
        assertThat(ReflectionTestUtils.getField(message, "token")).isNull();
        assertThat(ReflectionTestUtils.getField(message, "notification")).isNull();
        assertThat(ReflectionTestUtils.getField(message, "apnsConfig")).isNull();
        assertThat(data(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "type", "CHAT",
                "recipientUserId", "56",
                "roomId", "12",
                "messageId", "34",
                "title", "새 채팅 메시지",
                "body", "안녕하세요"
        ));
        AndroidConfig android = (AndroidConfig) ReflectionTestUtils.getField(message, "androidConfig");
        assertThat(android).isNotNull();
        assertThat(ReflectionTestUtils.getField(android, "priority")).isEqualTo("high");
    }

    @ParameterizedTest
    @ValueSource(ints = {119, 120, 121})
    void limitsPreviewOnlyWhenItExceeds120CodePoints(int length) throws Exception {
        String content = "가".repeat(length);

        sender.sendChat("test-fid", 56L, 12L, 34L, content);

        assertThat(data(sentMessage()).get("body"))
                .isEqualTo(length <= 120 ? content : "가".repeat(120) + "…");
    }

    @Test
    void truncationPreservesEmojiAtPreviewBoundary() throws Exception {
        sender.sendChat("test-fid", 56L, 12L, 34L, "가".repeat(119) + "😀끝");

        assertThat(data(sentMessage()).get("body"))
                .isEqualTo("가".repeat(119) + "😀…");
    }

    @ParameterizedTest
    @CsvSource({
            "UNREGISTERED, UNREGISTERED",
            "UNAVAILABLE, RETRYABLE_FAILURE",
            "INTERNAL, RETRYABLE_FAILURE",
            "QUOTA_EXCEEDED, RETRYABLE_FAILURE",
            "INVALID_ARGUMENT, REJECTED",
            "SENDER_ID_MISMATCH, REJECTED",
            "THIRD_PARTY_AUTH_ERROR, REJECTED"
    })
    void classifiesFirebaseFailuresWithoutRetrying(
            MessagingErrorCode code, FcmPushSender.SendResult expected
    ) throws Exception {
        FirebaseMessagingException failure = mock(FirebaseMessagingException.class);
        when(failure.getMessagingErrorCode()).thenReturn(code);
        when(messaging.send(any(Message.class))).thenThrow(failure);

        assertThat(sender.sendChat("test-fid", 56L, 12L, 34L, "hello"))
                .isEqualTo(expected);
        verify(messaging, times(1)).send(any(Message.class));
    }

    @Test
    void missingMessagingErrorCodeIsRejected() throws Exception {
        FirebaseMessagingException failure = mock(FirebaseMessagingException.class);
        when(messaging.send(any(Message.class))).thenThrow(failure);

        assertThat(sender.sendChat("test-fid", 56L, 12L, 34L, "hello"))
                .isEqualTo(REJECTED);
        verify(messaging, times(1)).send(any(Message.class));
    }

    private Message sentMessage() throws Exception {
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messaging).send(captor.capture());
        return captor.getValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void iosMessageHasVisibleApnsAlertSoundAndChatNavigation() throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("test-message-id");
        assertThat(sender.sendIosChat("ios-fid", 56L, 12L, 34L, "안녕하세요", 3L)).isEqualTo(SENT);
        Message message = sentMessage();
        assertThat(ReflectionTestUtils.getField(message, "fid")).isEqualTo("ios-fid");
        assertThat(ReflectionTestUtils.getField(message, "androidConfig")).isNull();
        assertThat(data(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "type", "CHAT",
                "recipientUserId", "56",
                "roomId", "12",
                "messageId", "34",
                "title", "새 채팅 메시지",
                "body", "안녕하세요"
        ));
        Object apns = ReflectionTestUtils.getField(message, "apnsConfig");
        assertThat((Map<String, String>) ReflectionTestUtils.getField(apns, "headers"))
                .containsEntry("apns-push-type", "alert").containsEntry("apns-priority", "10");
        Map<String, Object> payload = (Map<String, Object>) ReflectionTestUtils.getField(apns, "payload");
        Map<String, Object> aps = (Map<String, Object>) payload.get("aps");
        assertThat(aps).containsEntry("sound", "default").containsEntry("badge", 3);
        Object alert = aps.get("alert");
        assertThat(ReflectionTestUtils.getField(alert, "title")).isEqualTo("새 채팅 메시지");
        assertThat(ReflectionTestUtils.getField(alert, "body")).isEqualTo("안녕하세요");
    }

    @Test
    @SuppressWarnings("unchecked")
    void iosAlertAndDataShareTheSameUnicodeSafePreview() throws Exception {
        sender.sendIosChat("ios-fid", 56L, 12L, 34L, "가".repeat(119) + "😀끝", 1L);
        Message message = sentMessage();
        Object apns = ReflectionTestUtils.getField(message, "apnsConfig");
        Map<String, Object> payload = (Map<String, Object>) ReflectionTestUtils.getField(apns, "payload");
        Map<String, Object> aps = (Map<String, Object>) payload.get("aps");
        String preview = "가".repeat(119) + "😀…";
        assertThat(data(message)).containsEntry("body", preview);
        assertThat(ReflectionTestUtils.getField(aps.get("alert"), "body")).isEqualTo(preview);
    }

    @ParameterizedTest
    @CsvSource({"UNREGISTERED, UNREGISTERED", "UNAVAILABLE, RETRYABLE_FAILURE",
            "THIRD_PARTY_AUTH_ERROR, REJECTED"})
    void iosFailuresUseTheSameCleanupAndRetryPolicy(
            MessagingErrorCode code, FcmPushSender.SendResult expected) throws Exception {
        var failure = mock(FirebaseMessagingException.class);
        when(failure.getMessagingErrorCode()).thenReturn(code);
        when(messaging.send(any(Message.class))).thenThrow(failure);
        assertThat(sender.sendIosChat("ios-fid", 56L, 12L, 34L, "hello", 1L)).isEqualTo(expected);
        verify(messaging, times(1)).send(any(Message.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LOST", "FOUND"})
    void androidCommentsCarryPostNavigation(String postType) throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("test-id");
        assertThat(sender.sendComment("test-fid", postType, 12L, 34L, "title", "body")).isEqualTo(SENT);
        Message message = sentMessage();
        assertThat(data(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "type", "COMMENT", "postType", postType, "postId", "12", "commentId", "34",
                "title", "title", "body", "body"));
        assertThat(ReflectionTestUtils.getField(message, "fid")).isEqualTo("test-fid");
        Object android = ReflectionTestUtils.getField(message, "androidConfig");
        assertThat(ReflectionTestUtils.getField(android, "priority")).isEqualTo("high");
        assertThat(ReflectionTestUtils.getField(message, "apnsConfig")).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void iosCommentsHaveVisibleAlertAndPreserveChatBadge() throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("test-id");
        assertThat(sender.sendIosComment("ios-fid", "FOUND", 12L, 34L, "title", "body")).isEqualTo(SENT);
        Message message = sentMessage();
        assertThat(data(message)).containsEntry("type", "COMMENT").containsEntry("postType", "FOUND")
                .containsEntry("postId", "12").containsEntry("commentId", "34");
        Object apns = ReflectionTestUtils.getField(message, "apnsConfig");
        assertThat((Map<String, String>) ReflectionTestUtils.getField(apns, "headers"))
                .containsEntry("apns-push-type", "alert").containsEntry("apns-priority", "10");
        Map<String, Object> payload = (Map<String, Object>) ReflectionTestUtils.getField(apns, "payload");
        Map<String, Object> aps = (Map<String, Object>) payload.get("aps");
        assertThat(aps).containsEntry("sound", "default").doesNotContainKey("badge");
        assertThat(ReflectionTestUtils.getField(aps.get("alert"), "title")).isEqualTo("title");
        assertThat(ReflectionTestUtils.getField(aps.get("alert"), "body")).isEqualTo("body");
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> data(Message message) {
        return (Map<String, String>) ReflectionTestUtils.getField(message, "data");
    }
}
