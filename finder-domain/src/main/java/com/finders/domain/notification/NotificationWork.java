package com.finders.domain.notification;

import com.finders.domain.push.domain.PushPlatform;
import com.finders.domain.push.service.PushTargets.Target;

import java.time.LocalDateTime;
import java.util.UUID;

public final class NotificationWork {
    private NotificationWork() {}

    public record Event(UUID id, UUID leaseToken, int attempt, Long senderId, Long recipientId,
                        Long roomId, Long messageId, String title, String body) {}

    public record Delivery(UUID id, UUID leaseToken, int attempt, UUID notificationId,
                           Long senderId, Long recipientId, Long roomId, Long messageId,
                           String title, String body, Long deviceId, String installationId,
                           PushPlatform platform, LocalDateTime registeredAt) {
        public Target target() {
            return new Target(deviceId, recipientId, installationId, registeredAt, platform);
        }
    }

    public enum Outcome { SENT, UNREGISTERED, REJECTED, CANCELLED }
}
