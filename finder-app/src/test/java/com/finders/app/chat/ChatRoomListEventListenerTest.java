package com.finders.app.chat;

import com.finders.domain.chat.ChatRoomListChanged;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import java.util.List;
import static org.mockito.Mockito.*;

class ChatRoomListEventListenerTest {
    @Test void targetsParticipantsWithoutPublishingEmails() {
        var broker = mock(SimpMessagingTemplate.class);
        var listener = new ChatRoomListEventListener(broker);
        listener.onChanged(new ChatRoomListChanged(2L, List.of("a", "b")));
        var payload = new ChatRoomListEventListener.RoomListEvent("ROOM_LIST_CHANGED", 2L);
        verify(broker).convertAndSendToUser("a", "/queue/chat-rooms", payload);
        verify(broker).convertAndSendToUser("b", "/queue/chat-rooms", payload);
        verifyNoMoreInteractions(broker);
    }
}
