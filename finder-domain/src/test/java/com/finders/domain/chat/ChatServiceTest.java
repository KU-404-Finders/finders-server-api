package com.finders.domain.chat;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import java.util.Optional;
import java.util.List;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatServiceTest {
    private final ChatRoomRepository rooms = mock(ChatRoomRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final com.finders.domain.block.UserBlockService blocks = mock(com.finders.domain.block.UserBlockService.class);
    private final ChatService service = new ChatService(rooms, messages, users,
            events, mock(ChatPostLookup.class),
            blocks);

    private void user(long id) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(users.findByEmail("alice")).thenReturn(Optional.of(user));
        ChatRoom room = new ChatRoom(10L, 20L);
        ReflectionTestUtils.setField(room, "id", 1L);
        when(rooms.findById(1L)).thenReturn(Optional.of(room));
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room));
    }

    @Test void nonMemberCannotReadOrSend() {
        user(30);
        assertThatThrownBy(() -> service.history(1L, "alice", null, 50)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "hello")).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(messages);
        verify(events, never()).publishEvent(any(ChatMessageSent.class));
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
        assertThatThrownBy(() -> service.send(1L, "alice", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.send(1L, "alice", "a".repeat(2001))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(messages);
        verify(events, never()).publishEvent(any(ChatMessageSent.class));
    }

    @ParameterizedTest
    @ValueSource(longs = {10L, 20L})
    void sendsEventToOtherParticipant(long senderId) {
        user(senderId);
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> {
            ChatMessage saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 100L);
            return saved;
        });

        long recipientId = senderId == 10L ? 20L : 10L;
        when(messages.countUnreadForUser(recipientId)).thenReturn(3L);

        service.send(1L, "alice", "hello");

        verify(events).publishEvent(new ChatMessageSent(
                100L, 1L, senderId, recipientId, "hello", 3L));
    }

    @Test void failedMessageSaveDoesNotPublishChatEvent() {
        user(10);
        var failure = new IllegalStateException("message save failed");
        when(messages.save(any(ChatMessage.class))).thenThrow(failure);

        assertThatThrownBy(() -> service.send(1L, "alice", "hello"))
                .isSameAs(failure);

        verify(events, never()).publishEvent(any(ChatMessageSent.class));
    }

    @Test void blockedCommunicationCannotSaveMessageOrPublishPushEvent() {
        user(10);
        doThrow(new AccessDeniedException("blocked"))
                .when(blocks).requireCommunicationAllowed(10L, 20L);

        assertThatThrownBy(() -> service.send(1L, "alice", "hello"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(messages);
        verify(events, never()).publishEvent(any(ChatMessageSent.class));
    }

    @Test void rejectsUnboundedHistory() {
        user(10);
        assertThatThrownBy(() -> service.history(1L, "alice", null, 101)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(messages);
    }

    @Test void rejectsSelfChat() {
        user(10);
        assertThatThrownBy(() -> service.create("alice", 10L, com.finders.common.enums.ChatPostType.FOUND, 1L))
                .isInstanceOf(IllegalArgumentException.class);
        verify(rooms, never()).save(any());
    }

    private ChatMessage message(long id, long senderId) {
        var message = new ChatMessage(1L, senderId, "hello");
        ReflectionTestUtils.setField(message, "id", id);
        return message;
    }

    @Test void readCursorClearsOnlyOtherPersonsMessagesUpToCursor() {
        user(20);
        when(messages.existsByIdAndRoomId(100L, 1L)).thenReturn(true);
        when(messages.findByRoomIdAndIdLessThanOrderByIdDesc(eq(1L), anyLong(), any()))
                .thenReturn(List.of(message(101, 10), message(100, 10), message(99, 20)));
        assertThat(service.markRead(1L, "alice", 100L))
                .isEqualTo(new ChatService.ReadReceipt(1L, 20L, 100L));
        assertThat(service.history(1L, "alice", null, 50))
                .extracting(ChatService.MessageView::unreadCount).containsExactly(1, 0, 1);
        assertThat(service.readState(1L, "alice").recipientLastReadMessageId()).isEqualTo(100L);
        assertThat(service.readState(1L, "alice").creatorLastReadMessageId()).isNull();
    }

    @Test void duplicateOrDelayedReadDoesNotRegressCursor() {
        user(10);
        when(messages.existsByIdAndRoomId(anyLong(), eq(1L))).thenReturn(true);
        service.markRead(1L, "alice", 100L);
        assertThat(service.markRead(1L, "alice", 90L).lastReadMessageId()).isEqualTo(100L);
        assertThat(service.markRead(1L, "alice", 100L).lastReadMessageId()).isEqualTo(100L);
    }

    @Test void rejectsMissingForeignAndFutureMessageIds() {
        user(10);
        for (Long id : new Long[]{null, 0L, -1L, 500L}) {
            assertThatThrownBy(() -> service.markRead(1L, "alice", id))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(service.readState(1L, "alice").creatorLastReadMessageId()).isNull();
    }

    @Test void nonMemberCannotMarkReadOrFetchReadState() {
        user(30);
        assertThatThrownBy(() -> service.markRead(1L, "alice", 100L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.readState(1L, "alice")).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(messages);
    }

    @Test void historyAndReadStateDoNotAutomaticallyMarkAsRead() {
        user(10);
        when(messages.findByRoomIdAndIdLessThanOrderByIdDesc(eq(1L), anyLong(), any()))
                .thenReturn(List.of(message(10, 20)));
        assertThat(service.history(1L, "alice", null, 50).getFirst().unreadCount()).isEqualTo(1);
        assertThat(service.readState(1L, "alice").creatorLastReadMessageId()).isNull();
        verify(rooms, never()).findByIdForUpdate(anyLong());
    }
}
