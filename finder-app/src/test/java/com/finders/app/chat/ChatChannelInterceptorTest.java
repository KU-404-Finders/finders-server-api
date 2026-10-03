package com.finders.app.chat;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.domain.chat.ChatService;
import org.junit.jupiter.api.*;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.access.AccessDeniedException;
import java.security.Principal;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatChannelInterceptorTest {
    private final JwtProvider jwt = new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200);
    private final ChatService chats = mock(ChatService.class);
    private final ChatChannelInterceptor interceptor = new ChatChannelInterceptor(jwt, chats);

    private Message<byte[]> frame(StompHeaderAccessor accessor) {
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private Principal connect(String token) {
        var accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setNativeHeader("Authorization", "Bearer " + token);
        interceptor.preSend(frame(accessor), mock(MessageChannel.class));
        assertThat(accessor.getFirstNativeHeader("Authorization")).isNull();
        return accessor.getUser();
    }

    @Test void authenticatesAccessToken() {
        assertThat(connect(jwt.createAccessToken("alice@example.com")).getName()).isEqualTo("alice@example.com");
        verify(chats).requireUser("alice@example.com");
    }

    @Test void rejectsRefreshToken() {
        assertThatThrownBy(() -> connect(jwt.createRefreshToken("alice@example.com")))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void tracksAndRemovesAuthenticatedSessions() {
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId("session-1");
        connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken("alice@example.com"));
        interceptor.preSend(frame(connect), null);
        assertThat(interceptor.validSession("session-1")).isTrue();
        assertThat(interceptor.validSession("unknown")).isFalse();
        var disconnect = StompHeaderAccessor.create(StompCommand.DISCONNECT);
        disconnect.setSessionId("session-1");
        interceptor.preSend(frame(disconnect), null);
        assertThat(interceptor.validSession("session-1")).isFalse();
    }

    @Test void allowsOnlyOwnRoomListQueue() {
        Principal user = connect(jwt.createAccessToken("alice@example.com"));
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setUser(user);
        accessor.setDestination("/user/queue/chat-rooms");
        interceptor.preSend(frame(accessor), null);
        for (String destination : new String[]{"/user/bob/queue/chat-rooms", "/queue/chat-rooms", "/user/queue/*"}) {
            accessor.setDestination(destination);
            assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
        }
    }

    @Test void rejectsMissingToken() {
        assertThatThrownBy(() -> interceptor.preSend(frame(StompHeaderAccessor.create(StompCommand.CONNECT)), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsExpiredToken() {
        var expired = new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", -10, 7200);
        assertThatThrownBy(() -> connect(expired.createAccessToken("alice@example.com")))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsUnauthenticatedSubscribe() {
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/chat/rooms/1");
        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void checksMembershipForSubscribeAndSend() {
        Principal user = connect(jwt.createAccessToken("alice@example.com"));
        for (var command : new StompCommand[]{StompCommand.SEND, StompCommand.SUBSCRIBE}) {
            var accessor = StompHeaderAccessor.create(command);
            accessor.setUser(user);
            accessor.setDestination(command == StompCommand.SEND
                    ? "/app/chat/rooms/1/messages" : "/topic/chat/rooms/1");
            interceptor.preSend(frame(accessor), null);
        }
        verify(chats, times(2)).requireMember(1L, "alice@example.com");
    }

    @Test void rejectsNonMember() {
        Principal user = connect(jwt.createAccessToken("alice@example.com"));
        doThrow(new AccessDeniedException("forbidden")).when(chats).requireMember(2L, "alice@example.com");
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setUser(user);
        accessor.setDestination("/topic/chat/rooms/2");
        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsDirectBrokerSendAndWildcardSubscription() {
        Principal user = connect(jwt.createAccessToken("alice@example.com"));
        for (var command : new StompCommand[]{StompCommand.SEND, StompCommand.SUBSCRIBE}) {
            var accessor = StompHeaderAccessor.create(command);
            accessor.setUser(user);
            accessor.setDestination(command == StompCommand.SEND ? "/topic/chat/rooms/1" : "/topic/chat/rooms/*");
            assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
        }
    }

    @Test void readDestinationsRequireMembershipAndRejectWildcards() {
        Principal user = connect(jwt.createAccessToken("alice@example.com"));
        for (var command : new StompCommand[]{StompCommand.SEND, StompCommand.SUBSCRIBE}) {
            var accessor = StompHeaderAccessor.create(command);
            accessor.setUser(user);
            accessor.setDestination((command == StompCommand.SEND ? "/app" : "/topic") + "/chat/rooms/1/read");
            interceptor.preSend(frame(accessor), null);
            doThrow(new AccessDeniedException("forbidden")).when(chats).requireMember(2L, "alice@example.com");
            accessor.setDestination((command == StompCommand.SEND ? "/app" : "/topic") + "/chat/rooms/2/read");
            assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
            accessor.setDestination("/topic/chat/rooms/*/read");
            assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
        }
        verify(chats, times(2)).requireMember(1L, "alice@example.com");
    }
}
