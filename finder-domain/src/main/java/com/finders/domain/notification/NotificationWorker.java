package com.finders.domain.notification;

import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.ChatMessageRepository;
import com.finders.domain.notification.NotificationWork.*;
import com.finders.domain.push.service.PushTargets;
import com.finders.domain.push.domain.PushPlatform;
import com.finders.external.push.FcmPushSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

@Slf4j
public class NotificationWorker {
    private final NotificationStore store;
    private final ChatMessageRepository messages;
    private final PushTargets targets;
    private final UserBlockService blocks;
    private final Supplier<FcmPushSender> sender;
    private final Options options;
    private final NotificationSettingsStore settings;
    private final BiPredicate<Long, Long> watching;

    public record Options(int batchSize, int leaseSeconds, int eventAttempts, int deliveryAttempts) {
        public Options {
            if (batchSize < 1 || batchSize > 100 || leaseSeconds < 30 || leaseSeconds > 3600
                    || eventAttempts < 1 || eventAttempts > 10 || deliveryAttempts < 1 || deliveryAttempts > 10) {
                throw new IllegalArgumentException("Invalid notification worker limits");
            }
        }
    }

    public NotificationWorker(NotificationStore store, ChatMessageRepository messages, PushTargets targets, UserBlockService blocks,
                              Supplier<FcmPushSender> sender, Options options,
                              NotificationSettingsStore settings, BiPredicate<Long, Long> watching) {
        this.store = store;
        this.messages = messages;
        this.targets = targets;
        this.blocks = blocks;
        this.sender = sender;
        this.options = options;
        this.settings = settings;
        this.watching = watching;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void processEvents() {
        store.expireExhausted(options.eventAttempts(), options.deliveryAttempts(), options.batchSize());
        for (int i = 0; i < options.batchSize(); i++) {
            var next = store.claimEvent(options.eventAttempts(), options.leaseSeconds());
            if (next.isEmpty()) return;
            Event event = next.get();
            try {
                blocks.requireCommunicationAllowed(event.senderId(), event.recipientId());
                store.materialize(event);
            } catch (AccessDeniedException blocked) {
                store.cancelEvent(event);
            } catch (RuntimeException failure) {
                log.warn("알림 생성 실패 eventId={} failureType={}", event.id(), failure.getClass().getSimpleName());
                try { store.failEvent(event, options.eventAttempts()); }
                catch (RuntimeException persistenceFailure) {
                    log.warn("알림 생성 실패 기록 불가 eventId={}", event.id());
                }
            }
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void processDeliveries() {
        // Global push off pauses delivery without consuming attempts or deleting the inbox.
        FcmPushSender push = sender.get();
        if (push == null) return;
        for (int i = 0; i < options.batchSize(); i++) {
            var next = store.claimDelivery(options.deliveryAttempts(), options.leaseSeconds());
            if (next.isEmpty()) return;
            Delivery job = next.get();
            try {
                blocks.requireCommunicationAllowed(job.senderId(), job.recipientId());
                if (!targets.isCurrent(job.target())) {
                    store.finishDelivery(job, Outcome.CANCELLED);
                    continue;
                }
                var preferences = settings.get(job.recipientId());
                boolean enabled = switch (job.kind()) {
                    case CHAT -> preferences.chatEnabled();
                    case COMMENT -> preferences.commentEnabled();
                    case MATCH -> preferences.similarItemEnabled();
                };
                if (!enabled || preferences.quietHours().includes(Instant.now())) {
                    store.finishDelivery(job, Outcome.CANCELLED);
                    continue;
                }
                var match = job.kind() == NotificationKind.MATCH ? store.authorizeMatchDelivery(job) : java.util.Optional.<NotificationStore.MatchTarget>empty();
                boolean authorized = switch (job.kind()) {
                    case CHAT -> !watching.test(job.recipientId(), job.roomId()) && store.authorizeChatDelivery(job);
                    case COMMENT -> store.authorizeCommentDelivery(job);
                    case MATCH -> match.isPresent();
                };
                if (!authorized) {
                    store.finishDelivery(job, Outcome.CANCELLED);
                    continue;
                }
                var result = switch (job.kind()) {
                    case CHAT -> switch (job.platform()) {
                        case ANDROID -> push.sendChat(job.installationId(), job.recipientId(),
                                job.roomId(), job.messageId(),
                                job.title(), job.body());
                        case IOS -> push.sendIosChat(job.installationId(), job.recipientId(),
                                job.roomId(), job.messageId(),
                                job.title(), job.body(), messages.countUnreadForUser(job.recipientId()));
                    };
                    case COMMENT -> switch (job.platform()) {
                        case ANDROID -> push.sendComment(job.installationId(), job.postType().name(), job.postId(),
                                job.commentId(), job.title(), job.body());
                        case IOS -> push.sendIosComment(job.installationId(), job.postType().name(), job.postId(),
                                job.commentId(), job.title(), job.body());
                    };
                    case MATCH -> {
                        var target = match.orElseThrow();
                        yield push.sendMatch(job.installationId(), job.platform() == PushPlatform.IOS,
                                job.postType().name(), job.postId(), target.ownPostType().name(),
                                target.ownPostIds().getFirst(), target.ownPostIds().size(), job.title(), job.body());
                    }
                };
                switch (result) {
                    case SENT -> store.finishDelivery(job, Outcome.SENT);
                    case UNREGISTERED -> store.finishDelivery(job, Outcome.UNREGISTERED);
                    case REJECTED -> store.finishDelivery(job, Outcome.REJECTED);
                    case RETRYABLE_FAILURE -> store.failDelivery(job, options.deliveryAttempts());
                }
            } catch (AccessDeniedException blocked) {
                store.finishDelivery(job, Outcome.CANCELLED);
            } catch (RuntimeException failure) {
                log.warn("알림 발송 처리 실패 deliveryId={} failureType={}", job.id(), failure.getClass().getSimpleName());
                try { store.failDelivery(job, options.deliveryAttempts()); }
                catch (RuntimeException persistenceFailure) {
                    // A persisted lease survives even if the status write failed.
                    log.warn("알림 발송 실패 기록 불가 deliveryId={}", job.id());
                }
            }
        }
    }
}
