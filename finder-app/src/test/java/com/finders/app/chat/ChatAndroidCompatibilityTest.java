package com.finders.app.chat;

import com.finders.app.common.exception.GlobalExceptionHandler;
import com.finders.domain.chat.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.Instant;
import java.util.List;
import static com.finders.common.enums.ChatPostType.FOUND;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ChatAndroidCompatibilityTest {
    final ChatService chats = mock(ChatService.class);
    final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new ChatController(chats, mock(SimpMessagingTemplate.class)))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    ChatService.RoomView room() {
        return new ChatService.RoomView(7L, 1L, 2L, Instant.parse("2026-10-24T08:00:00Z"),
                FOUND, 10L, "지갑 습득", "지갑 습득", 42L, "안녕하세요",
                Instant.parse("2026-10-24T08:10:00Z"), 1L, "상대방", 2L);
    }

    @Test void currentAndroidRecipientOnlyJsonIsAccepted() throws Exception {
        when(chats.create("alice", 2L, null, null)).thenReturn(room());
        mvc.perform(post("/api/v1/chat/rooms").principal(() -> "alice")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"recipientId\":2}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.creatorId").value(1))
                .andExpect(jsonPath("$.data.recipientId").value(2))
                .andExpect(jsonPath("$.data.createdAt").isString());
        verify(chats).create("alice", 2L, null, null);
    }

    @Test void upgradedAndroidCanSendPostFieldsOnSameEndpoint() throws Exception {
        when(chats.create("alice", 2L, FOUND, 10L)).thenReturn(room());
        mvc.perform(post("/api/v1/chat/rooms").principal(() -> "alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientId\":2,\"postType\":\"FOUND\",\"postId\":10}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.postId").value(10))
                .andExpect(jsonPath("$.data.roomName").value("지갑 습득"));
        verify(chats).create("alice", 2L, FOUND, 10L);
    }

    @Test void listRemainsArrayWithOriginalFieldsAndAdditionalPreviewFields() throws Exception {
        when(chats.list("alice", 0)).thenReturn(List.of(room()));
        mvc.perform(get("/api/v1/chat/rooms").principal(() -> "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].id").value(7))
                .andExpect(jsonPath("$.data[0].creatorId").value(1))
                .andExpect(jsonPath("$.data[0].recipientId").value(2))
                .andExpect(jsonPath("$.data[0].createdAt").isString())
                .andExpect(jsonPath("$.data[0].lastMessage").value("안녕하세요"))
                .andExpect(jsonPath("$.data[0].lastMessageAt").isString())
                .andExpect(jsonPath("$.data[0].lastMessageSenderId").value(1))
                .andExpect(jsonPath("$.data[0].otherUserName").value("상대방"))
                .andExpect(jsonPath("$.data[0].unreadMessageCount").value(2));
    }
    @Test void detailReturnsRoomObjectWithViewerFields() throws Exception {
        when(chats.detail(7L, "alice")).thenReturn(room());
        mvc.perform(get("/api/v1/chat/rooms/7").principal(() -> "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.roomName").value("지갑 습득"))
                .andExpect(jsonPath("$.data.otherUserName").value("상대방"))
                .andExpect(jsonPath("$.data.unreadMessageCount").value(2));
        verify(chats).detail(7L, "alice");
    }
}
