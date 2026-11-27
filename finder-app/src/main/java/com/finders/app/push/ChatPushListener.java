package com.finders.app.push;

import com.finders.domain.chat.ChatMessageSent;
import com.finders.domain.block.UserBlockService;
import com.finders.domain.push.service.PushTargets;
import com.finders.domain.push.service.PushTargets.Target;
import com.finders.external.push.FcmPushSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.time.Duration;
import java.util.concurrent.Semaphore;

@Component
@Slf4j
@ConditionalOnProperty(prefix = "push", name = "enabled", havingValue = "true")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("!${notifications.enabled:false}")
public class ChatPushListener {
    private final PushTargets targets;
    private final FcmPushSender sender;
    private final TaskScheduler scheduler;
    private final UserBlockService blocks;
    // Includes running work and delayed retries: the scheduler's queue cannot grow without bound.
    private final Semaphore capacity = new Semaphore(100);

    public ChatPushListener(PushTargets targets, FcmPushSender sender,
                            @Qualifier("chatPushScheduler") TaskScheduler scheduler, UserBlockService blocks) {
        this.targets = targets;
        this.sender = sender;
        this.scheduler = scheduler;
        this.blocks = blocks;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessage(ChatMessageSent event) {
        submit(() -> {
            for (Target target : targets.forUser(event.recipientId())) {
                // Separate work per device so one failure never stops the other devices.
                submit(() -> deliver(event, target, 1), Duration.ZERO);
            }
        }, Duration.ZERO);
    }

    private void deliver(ChatMessageSent event, Target target, int attempt) {
        try {
            blocks.requireCommunicationAllowed(event.senderId(), event.recipientId());
        } catch (org.springframework.security.access.AccessDeniedException exception) {
            return;
        }
        if (!targets.isCurrent(target)) return;

        var result = switch (target.platform()) {
            case ANDROID -> sender.sendChat(target.installationId(), event.recipientId(),
                    event.roomId(), event.messageId(), event.content());
            case IOS -> sender.sendIosChat(target.installationId(), event.recipientId(),
                    event.roomId(), event.messageId(), event.content(), event.recipientUnreadCount());
        };
        switch (result) {
            case SENT -> { }
            case UNREGISTERED -> targets.removeUnregistered(target);
            case REJECTED -> log.warn("채팅 푸시 요청 거부 messageId={}", event.messageId());
            case RETRYABLE_FAILURE -> {
                if (attempt < 3) {
                    // 60s then 120s; never immediately retry quota errors.
                    submit(() -> deliver(event, target, attempt + 1), Duration.ofSeconds(60L * attempt));
                } else {
                    log.warn("채팅 푸시 재시도 소진 messageId={}", event.messageId());
                }
            }
        }
    }

    private void submit(Runnable task, Duration delay) {
        if (!capacity.tryAcquire()) {
            log.warn("채팅 푸시 대기열 초과");
            return;
        }
        try {
            scheduler.schedule(() -> {
                try {
                    task.run();
                } catch (RuntimeException exception) {
                    // Never log the payload, FID, SDK exception text or credentials.
                    log.warn("채팅 푸시 처리 실패 type={}", exception.getClass().getSimpleName());
                } finally {
                    capacity.release();
                }
            }, Instant.now().plus(delay));
        } catch (RuntimeException exception) {
            capacity.release();
            log.warn("채팅 푸시 작업 등록 실패 type={}", exception.getClass().getSimpleName());
        }
    }
}
