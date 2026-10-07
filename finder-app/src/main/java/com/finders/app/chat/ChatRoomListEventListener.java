package com.finders.app.chat;

import com.finders.domain.chat.ChatRoomListChanged;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChatRoomListEventListener {
    private final SimpMessagingTemplate broker;
    public record RoomListEvent(String type, Long roomId) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChanged(ChatRoomListChanged event) {
        // An invalidation, not a visibility snapshot: GET the list to handle reordered events.
        var payload = new RoomListEvent("ROOM_LIST_CHANGED", event.roomId());
        for (String email : event.recipientEmails()) {
            try {
                broker.convertAndSendToUser(email, "/queue/chat-rooms", payload);
            } catch (RuntimeException ex) {
                // DB already committed; clients recover via REST on reconnect/resume.
                log.warn("채팅방 목록 알림 전송 실패 roomId={}", event.roomId());
            }
        }
    }
}
