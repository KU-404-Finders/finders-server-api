package com.finders.app.chat;

import com.finders.domain.chat.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatReadControllerTest {
    private final ChatService chats = mock(ChatService.class);
    private final SimpMessagingTemplate broker = mock(SimpMessagingTemplate.class);
    private final ChatController controller = new ChatController(chats, broker);

    @Test void restReadReturnsAndPublishesCommittedEffectiveCursor() {
        var receipt = new ChatService.ReadReceipt(1L, 20L, 100L);
        when(chats.markRead(1L, "b", 90L)).thenReturn(receipt);
        var response = controller.markRead(() -> "b", 1L, new ChatController.ReadRequest(90L));
        assertThat(response.data()).isEqualTo(receipt);
        var order = inOrder(chats, broker);
        order.verify(chats).markRead(1L, "b", 90L);
        order.verify(broker).convertAndSend("/topic/chat/rooms/1/read", receipt);
    }

    @Test void serviceFailureMustNotPublishReadReceipt() {
        when(chats.markRead(1L, "c", 100L)).thenThrow(new AccessDeniedException("forbidden"));
        assertThatThrownBy(() -> controller.markRead(() -> "c", 1L, new ChatController.ReadRequest(100L)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(broker);
    }
}
