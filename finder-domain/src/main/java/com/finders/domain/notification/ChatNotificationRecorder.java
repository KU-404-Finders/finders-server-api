package com.finders.domain.notification;

import com.finders.domain.chat.ChatMessageSent;
import com.finders.domain.chat.ChatMessageRead;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;

/** Synchronous: failure must roll back the original chat transaction, never run AFTER_COMMIT/async. */
@RequiredArgsConstructor
public class ChatNotificationRecorder {
    private final NotificationStore store;

    @EventListener
    public void record(ChatMessageSent event) {
        store.appendChat(event);
    }
    @EventListener
    public void markRead(ChatMessageRead event) {
        store.markChatRead(event);
    }
}
