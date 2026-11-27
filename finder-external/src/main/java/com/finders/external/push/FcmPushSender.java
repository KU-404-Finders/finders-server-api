package com.finders.external.push;

import com.google.firebase.messaging.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
        prefix = "push",
        name = "enabled",
        havingValue = "true"
)
public class FcmPushSender {

    private final FirebaseMessaging firebaseMessaging;

    public enum SendResult {
        SENT,
        UNREGISTERED,
        RETRYABLE_FAILURE,
        REJECTED
    }

    public SendResult sendChat(
            String installationId,
            long recipientUserId,
            Long roomId,
            Long messageId,
            String content
    ) {
        return sendChat(installationId, recipientUserId, roomId, messageId, "새 채팅 메시지", content);
    }

    public SendResult sendChat(String installationId, long recipientUserId, Long roomId, Long messageId,
                               String title, String content) {
        Message message = chatMessage(installationId, recipientUserId, roomId, messageId, title, content)
                .setAndroidConfig(
                        AndroidConfig.builder()
                                .setPriority(AndroidConfig.Priority.HIGH)
                                .build()
                )
                .build();

        return send(message);
    }

    public SendResult sendIosChat(String installationId, long recipientUserId, Long roomId, Long messageId,
                                  String content, long unreadCount) {
        return sendIosChat(installationId, recipientUserId, roomId, messageId, "새 채팅 메시지", content, unreadCount);
    }

    public SendResult sendIosChat(String installationId, long recipientUserId, Long roomId, Long messageId,
                                  String title, String content, long unreadCount) {
        Message message = chatMessage(installationId, recipientUserId, roomId, messageId, title, content)
                .setApnsConfig(ApnsConfig.builder()
                        .putHeader("apns-push-type", "alert")
                        .putHeader("apns-priority", "10")
                        .setAps(Aps.builder()
                                .setAlert(ApsAlert.builder()
                                        .setTitle(title)
                                        .setBody(preview(content))
                                        .build())
                                .setSound("default")
                                // iOS shows the number as sent (no increment); clamp to a sane range.
                                .setBadge((int) Math.max(0, Math.min(unreadCount, 9999)))
                                .build())
                        .build())
                .build();
        return send(message);
    }

    public SendResult sendComment(String installationId, String postType, Long postId, Long commentId,
                                  String title, String content) {
        Message message = commentMessage(installationId, postType, postId, commentId, title, content)
                .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                .build();
        return send(message);
    }

    public SendResult sendIosComment(String installationId, String postType, Long postId, Long commentId,
                                     String title, String content) {
        // Keep the existing chat-message badge contract; comments do not overwrite it.
        Message message = commentMessage(installationId, postType, postId, commentId, title, content)
                .setApnsConfig(postAlert(title, content))
                .build();
        return send(message);
    }

    private ApnsConfig postAlert(String title, String content) {
        return ApnsConfig.builder()
                .putHeader("apns-push-type", "alert")
                .putHeader("apns-priority", "10")
                .setAps(Aps.builder()
                        .setAlert(ApsAlert.builder().setTitle(title).setBody(preview(content)).build())
                        .setSound("default")
                        .build())
                .build();
    }

    public SendResult sendMatch(String installationId, boolean ios, String postType, long postId,
                                String ownPostType, long ownPostId, int matchCount, String title, String content) {
        var message = Message.builder().setFid(installationId)
                .putData("type", "MATCH")
                .putData("postType", postType)
                .putData("postId", Long.toString(postId))
                .putData("ownPostType", ownPostType)
                .putData("ownPostId", Long.toString(ownPostId))
                .putData("matchCount", Integer.toString(matchCount))
                .putData("title", title)
                .putData("body", preview(content));
        if (ios) {
            message.setApnsConfig(postAlert(title, content));
        } else {
            message.setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build());
        }
        return send(message.build());
    }

    private Message.Builder commentMessage(String installationId, String postType, Long postId,
                                           Long commentId, String title, String content) {
        return Message.builder()
                .setFid(installationId)
                .putData("type", "COMMENT")
                .putData("postType", postType)
                .putData("postId", postId.toString())
                .putData("commentId", commentId.toString())
                .putData("title", title)
                .putData("body", preview(content));
    }

    private Message.Builder chatMessage(String installationId, long recipientUserId, Long roomId, Long messageId,
                                         String title, String content) {
        return Message.builder()
                .setFid(installationId)
                .putData("type", "CHAT")
                .putData("recipientUserId", Long.toString(recipientUserId))
                .putData("roomId", roomId.toString())
                .putData("messageId", messageId.toString())
                .putData("title", title)
                .putData("body", preview(content));
    }

    private SendResult send(Message message) {
        try {
            firebaseMessaging.send(message);
            return SendResult.SENT;
        } catch (FirebaseMessagingException exception) {
            MessagingErrorCode code = exception.getMessagingErrorCode();

            log.warn("푸시 발송 실패 code={}", code);

            if (code == null) {
                return SendResult.REJECTED;
            }

            return switch (code) {
                case UNREGISTERED -> SendResult.UNREGISTERED;

                case UNAVAILABLE, INTERNAL, QUOTA_EXCEEDED ->
                        SendResult.RETRYABLE_FAILURE;

                default -> SendResult.REJECTED;
            };
        }
    }

    private String preview(String content) {
        int length = content.codePointCount(0, content.length());

        if (length <= 120) {
            return content;
        }

        int end = content.offsetByCodePoints(0, 120);
        return content.substring(0, end) + "…";
    }
}
