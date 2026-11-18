package com.finders.app.chat;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.domain.chat.ChatService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.*;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.*;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

class ChatBrokerIntegrationTest {
    @Configuration
    @Import({ChatWebSocketConfig.class, ChatChannelInterceptor.class, ChatController.class})
    static class Config {
        @Bean JwtProvider jwtProvider() {
            return new JwtProvider("test-only-secret-with-at-least-thirty-two-bytes", 3600, 7200);
        }
        @Bean com.finders.external.redis.service.ChatPresence presence() {
            return mock(com.finders.external.redis.service.ChatPresence.class);
        }
        @Bean ChatService chatService() { return mock(ChatService.class); }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void broadcastsMessagesAndReadReceiptsToBothAuthenticatedSubscribers(boolean reading) throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(Config.class);
            context.refresh();
            var authentication = context.getBean(ChatChannelInterceptor.class);
            var jwt = context.getBean(JwtProvider.class);
            var chats = context.getBean(ChatService.class);
            var inbound = context.getBean("clientInboundChannel", MessageChannel.class);
            var outbound = context.getBean("clientOutboundChannel", AbstractSubscribableChannel.class);
            var broker = context.getBean(SimpleBrokerMessageHandler.class);
            var received = new LinkedBlockingQueue<Message<?>>();
            outbound.subscribe(message -> {
                if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.MESSAGE) {
                    received.add(message);
                }
            });
            java.security.Principal sender = null;
            for (String name : new String[]{"alice", "bob"}) {
                var account = com.finders.domain.user.domain.User.builder().email(name).build();
                org.springframework.test.util.ReflectionTestUtils.setField(account, "id", 1L);
                when(chats.requireUser(name)).thenReturn(account);
                var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
                connect.setSessionId(name);
                connect.setNativeHeader("Authorization", "Bearer " + jwt.createAccessToken(name, 1L));
                // WebSocket transport normally retains the authenticated principal for later frames.
                var connected = frame(connect, "");
                authentication.preSend(connected, inbound);
                broker.handleMessage(connected);
                if (name.equals("alice")) sender = connect.getUser();
                var subscribe = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
                subscribe.setSessionId(name);
                subscribe.setUser(connect.getUser());
                subscribe.setSubscriptionId("chat");
                subscribe.setDestination("/topic/chat/rooms/1" + (reading ? "/read" : ""));
                inbound.send(frame(subscribe, ""));
            }
            var lookup = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
            lookup.setDestination("/topic/chat/rooms/1" + (reading ? "/read" : ""));
            var lookupMessage = MessageBuilder.createMessage(new byte[0], lookup.getMessageHeaders());
            await().atMost(5, TimeUnit.SECONDS).until(() ->
                    broker.getSubscriptionRegistry().findSubscriptions(lookupMessage).size() == 2);
            when(chats.send(1L, "alice", "hello")).thenReturn(
                    new ChatService.MessageView(42L, 1L, 10L, "hello", Instant.parse("2026-01-01T00:00:00Z"), 1,
                            com.finders.common.enums.ChatPostType.FOUND, 7L));
            when(chats.markRead(1L, "alice", 42L)).thenReturn(new ChatService.ReadReceipt(1L, 10L, 42L));
            var send = StompHeaderAccessor.create(StompCommand.SEND);
            send.setSessionId("alice");
            send.setUser(sender);
            send.setDestination("/app/chat/rooms/1/" + (reading ? "read" : "messages"));
            send.setContentType(org.springframework.util.MimeTypeUtils.APPLICATION_JSON);
            inbound.send(frame(send, reading ? "{\"lastReadMessageId\":42}" : "{\"content\":\"hello\"}"));
            if (reading) verify(chats, timeout(5000)).markRead(1L, "alice", 42L);
            else verify(chats, timeout(5000)).send(1L, "alice", "hello");
            var first = received.poll(5, TimeUnit.SECONDS);
            var second = received.poll(5, TimeUnit.SECONDS);
            assertThat(first).isNotNull();
            assertThat(second).isNotNull();
            assertThat(java.util.Set.of(SimpMessageHeaderAccessor.getSessionId(first.getHeaders()),
                    SimpMessageHeaderAccessor.getSessionId(second.getHeaders()))).containsExactlyInAnyOrder("alice", "bob");
            var json = new String((byte[]) first.getPayload(), StandardCharsets.UTF_8);
            if (reading) assertThat(json).contains("\"readerId\":10", "\"lastReadMessageId\":42");
            else assertThat(json).contains("\"id\":42", "\"content\":\"hello\"", "\"unreadCount\":1",
                    "\"postType\":\"FOUND\"", "\"postId\":7", "\"createdAt\":");
        }
    }

    private Message<byte[]> frame(StompHeaderAccessor headers, String body) {
        headers.setSessionAttributes(new java.util.concurrent.ConcurrentHashMap<>());
        headers.setLeaveMutable(true);
        return MessageBuilder.createMessage(body.getBytes(StandardCharsets.UTF_8), headers.getMessageHeaders());
    }
}
