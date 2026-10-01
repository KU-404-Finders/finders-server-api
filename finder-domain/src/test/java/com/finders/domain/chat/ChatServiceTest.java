package com.finders.domain.chat;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatServiceTest {
    private final ChatRoomRepository rooms = mock(ChatRoomRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ChatService service = new ChatService(rooms, messages, users);

    private void user(long id) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(users.findByEmail("alice")).thenReturn(Optional.of(user));
        when(rooms.findById(1L)).thenReturn(Optional.of(new ChatRoom(10L, 20L)));
    }

    @Test void nonMemberCannotReadOrSend() {
        user(30);
        assertThatThrownBy(() -> service.history(1L, "alice", null, 50)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "hello")).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(messages);
    }

    @Test void senderComesFromAuthenticatedUser() {
        user(10);
        when(messages.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var response = service.send(1L, "alice", "hello");
        assertThat(response.senderId()).isEqualTo(10L);
        assertThat(response.roomId()).isEqualTo(1L);
        assertThat(response.content()).isEqualTo("hello");
    }

    @Test void rejectsBlankAndOversizedMessages() {
        user(10);
        assertThatThrownBy(() -> service.send(1L, "alice", "  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "a".repeat(2001))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(messages);
    }

    @Test void rejectsUnboundedHistory() {
        user(10);
        assertThatThrownBy(() -> service.history(1L, "alice", null, 101)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(messages);
    }

    @Test void rejectsSelfChat() {
        user(10);
        assertThatThrownBy(() -> service.create("alice", 10L)).isInstanceOf(IllegalArgumentException.class);
        verify(rooms, never()).save(any());
    }
}
