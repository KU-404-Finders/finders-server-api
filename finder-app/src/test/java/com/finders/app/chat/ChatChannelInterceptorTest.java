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
    private final com.finders.external.redis.service.ChatPresence presence =
            mock(com.finders.external.redis.service.ChatPresence.class);
    private final ChatChannelInterceptor interceptor = new ChatChannelInterceptor(jwt, chats, presence);

    @BeforeEach void accountIdentity() {
        var user = com.finders.domain.user.domain.User.builder().email("alice@example.com").build();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", 1L);
        when(chats.requireUser("alice@example.com")).thenReturn(user);
    }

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
        assertThat(connect(jwt.createAccessToken("alice@example.com", 1L)).getName()).isEqualTo("alice@example.com");
        verify(chats, atLeastOnce()).requireUser("alice@example.com");
    }

    @Test void alreadySubscribedSessionCannotReceiveRoomMessagesAfterBlock() {
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId("blocked-session");
        connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken("alice@example.com", 1L));
        interceptor.preSend(frame(connect), null);
        var sub = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        sub.setSessionId("blocked-session"); sub.setUser(connect.getUser());
        sub.setSubscriptionId("room-messages"); sub.setDestination("/topic/chat/rooms/2");
        interceptor.preSend(frame(sub), null);
        assertThat(interceptor.validDelivery("blocked-session", "room-messages")).isTrue();
        doThrow(new AccessDeniedException("blocked")).when(chats).requireMember(2L, "alice@example.com");
        assertThat(interceptor.validDelivery("blocked-session", "room-messages")).isFalse();
        assertThat(interceptor.validDelivery("blocked-session", "private-errors")).isTrue();
    }

    @Test void leavingRevokesOnlyThatRoomsSubscriptionsUntilFreshSubscribe() {
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId("a");
        connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken("alice@example.com", 1L));
        interceptor.preSend(frame(connect), null);
        for (String id : new String[]{"messages", "read"}) {
            var sub = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
            sub.setSessionId("a"); sub.setUser(connect.getUser()); sub.setSubscriptionId(id);
            sub.setDestination("/topic/chat/rooms/2" + (id.equals("read") ? "/read" : ""));
            interceptor.preSend(frame(sub), null);
        }
        assertThat(interceptor.validDelivery("a", "messages")).isTrue();
        interceptor.revoke(new com.finders.domain.chat.ChatSubscriptionRevoked("alice@example.com", 2L));
        assertThat(interceptor.validDelivery("a", "messages")).isFalse();
        assertThat(interceptor.validDelivery("a", "read")).isFalse();
        assertThat(interceptor.validDelivery("a", "room-list")).isTrue();
        var fresh = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        fresh.setSessionId("a"); fresh.setUser(connect.getUser()); fresh.setSubscriptionId("fresh");
        fresh.setDestination("/topic/chat/rooms/2");
        interceptor.preSend(frame(fresh), null);
        assertThat(interceptor.validDelivery("a", "fresh")).isTrue();
        assertThat(interceptor.validDelivery("a", "messages")).isFalse();
        interceptor.revoke(new com.finders.domain.chat.ChatSubscriptionRevoked("alice@example.com", null));
        assertThat(interceptor.validDelivery("a", "fresh")).isFalse();
        assertThat(interceptor.validDelivery("a", "room-list")).isFalse();
        assertThatThrownBy(() -> interceptor.preSend(frame(fresh), null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void onlyMessageSubscriptionsRenewPresenceAndUnsubscribeStopsRenewal() {
        when(chats.requireMember(2L, "alice@example.com")).thenReturn(7L);
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId("presence-session");
        connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken("alice@example.com", 1L));
        interceptor.preSend(frame(connect), null);
        for (String id : new String[]{"read", "messages"}) {
            var sub = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
            sub.setSessionId("presence-session");
            sub.setUser(connect.getUser());
            sub.setSubscriptionId(id);
            sub.setDestination("/topic/chat/rooms/2" + (id.equals("read") ? "/read" : ""));
            interceptor.preSend(frame(sub), null);
        }
        var lease = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(presence).renew(eq(7L), eq(2L), lease.capture());
        var unsubscribe = StompHeaderAccessor.create(StompCommand.UNSUBSCRIBE);
        unsubscribe.setSessionId("presence-session");
        unsubscribe.setUser(connect.getUser());
        unsubscribe.setSubscriptionId("messages");
        interceptor.preSend(frame(unsubscribe), null);
        interceptor.renewPresence();
        verify(presence).remove(7L, 2L, lease.getValue());
        verifyNoMoreInteractions(presence);
    }

    @Test void previousAccountTokenAndConnectedSessionCannotAccessRejoinedAccount() {
        String token = jwt.createAccessToken("alice@example.com", 1L);
        var principal = connect(token);
        var fresh = com.finders.domain.user.domain.User.builder().email("alice@example.com").build();
        org.springframework.test.util.ReflectionTestUtils.setField(fresh, "id", 25L);
        when(chats.requireUser("alice@example.com")).thenReturn(fresh);
        assertThat(interceptor.valid(principal)).isFalse();
        assertThatThrownBy(() -> connect(token)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> connect(jwt.createWithdrawalToken("alice@example.com", 25L)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsRefreshToken() {
        assertThatThrownBy(() -> connect(jwt.createRefreshToken("alice@example.com", 1L)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void tracksAndRemovesAuthenticatedSessions() {
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId("session-1");
        connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken("alice@example.com", 1L));
        interceptor.preSend(frame(connect), null);
        assertThat(interceptor.validSession("session-1")).isTrue();
        assertThat(interceptor.validSession("unknown")).isFalse();
        var disconnect = StompHeaderAccessor.create(StompCommand.DISCONNECT);
        disconnect.setSessionId("session-1");
        interceptor.preSend(frame(disconnect), null);
        assertThat(interceptor.validSession("session-1")).isFalse();
    }

    @Test void allowsOnlyOwnRoomListQueue() {
        Principal user = connect(jwt.createAccessToken("alice@example.com", 1L));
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
        assertThatThrownBy(() -> connect(expired.createAccessToken("alice@example.com", 1L)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsUnauthenticatedSubscribe() {
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/chat/rooms/1");
        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void checksMembershipForSubscribeAndSend() {
        Principal user = connect(jwt.createAccessToken("alice@example.com", 1L));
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
        Principal user = connect(jwt.createAccessToken("alice@example.com", 1L));
        doThrow(new AccessDeniedException("forbidden")).when(chats).requireMember(2L, "alice@example.com");
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setUser(user);
        accessor.setDestination("/topic/chat/rooms/2");
        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsDirectBrokerSendAndWildcardSubscription() {
        Principal user = connect(jwt.createAccessToken("alice@example.com", 1L));
        for (var command : new StompCommand[]{StompCommand.SEND, StompCommand.SUBSCRIBE}) {
            var accessor = StompHeaderAccessor.create(command);
            accessor.setUser(user);
            accessor.setDestination(command == StompCommand.SEND ? "/topic/chat/rooms/1" : "/topic/chat/rooms/*");
            assertThatThrownBy(() -> interceptor.preSend(frame(accessor), null)).isInstanceOf(AccessDeniedException.class);
        }
    }

    @Test void readDestinationsRequireMembershipAndRejectWildcards() {
        Principal user = connect(jwt.createAccessToken("alice@example.com", 1L));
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
