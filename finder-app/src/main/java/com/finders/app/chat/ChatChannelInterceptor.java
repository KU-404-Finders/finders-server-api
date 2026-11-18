package com.finders.app.chat;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.domain.chat.ChatService;
import com.finders.external.redis.service.ChatPresence;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.access.AccessDeniedException;
import java.security.Principal;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class ChatChannelInterceptor implements ChannelInterceptor {
    private final JwtProvider jwt;
    private final ChatService chats;
    private final ChatPresence presence;
    private final ConcurrentHashMap<String, Principal> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, Subscription>> subscriptions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, java.util.Set<String>> revoked = new ConcurrentHashMap<>();
    private static final Pattern SEND = Pattern.compile("/app/chat/rooms/([1-9][0-9]*)/(?:messages|read)");
    private static final Pattern SUBSCRIBE = Pattern.compile("/topic/chat/rooms/([1-9][0-9]*)(?:/read)?");

    private record Subscription(long roomId, Long userId, String lease) {}

    // Never expose the token via Principal#toString or outbound headers.
    private static final class ChatPrincipal implements Principal {
        private final String email;
        private final String token;
        ChatPrincipal(String email, String token) { this.email = email; this.token = token; }
        public String getName() { return email; }
    }

    public boolean valid(Principal principal) {
        if (!(principal instanceof ChatPrincipal p) || !jwt.isAccessToken(p.token)) return false;
        try {
            return chats.requireUser(p.email).getId().equals(jwt.getUserIdFromToken(p.token));
        } catch (AccessDeniedException ex) {
            return false;
        }
    }

    public boolean validSession(String sessionId) {
        return sessionId != null && valid(sessions.get(sessionId));
    }

    public boolean validDelivery(String sessionId, String subscriptionId) {
        if (!validSession(sessionId)) return false;
        Principal principal = sessions.get(sessionId);
        if (principal == null) return false;
        try {
            chats.requireUser(principal.getName());
            var subscription = subscriptions.getOrDefault(sessionId, new ConcurrentHashMap<>())
                    .get(subscriptionId == null ? "" : subscriptionId);
            if (subscription != null) chats.requireMember(subscription.roomId(), principal.getName());
        }
        catch (AccessDeniedException ex) { return false; }
        return !revoked.getOrDefault(sessionId, java.util.Set.of()).contains(subscriptionId == null ? "" : subscriptionId);
    }

    @org.springframework.transaction.event.TransactionalEventListener
    public synchronized void revoke(com.finders.domain.chat.ChatSubscriptionRevoked event) {
        sessions.forEach((sessionId, principal) -> {
            if (!principal.getName().equals(event.email())) return;
            if (event.roomId() == null) {
                clearSession(sessionId);
            } else {
                var roomSubscriptions = subscriptions.get(sessionId);
                if (roomSubscriptions != null) roomSubscriptions.forEach((id, subscription) -> {
                    if (subscription.roomId() == event.roomId()) {
                        revoked.computeIfAbsent(sessionId, key -> ConcurrentHashMap.newKeySet()).add(id);
                        removePresence(subscription);
                    }
                });
            }
        });
    }

    private void clearSession(String sessionId) {
        sessions.remove(sessionId);
        var removed = subscriptions.remove(sessionId);
        if (removed != null) removed.values().forEach(this::removePresence);
        revoked.remove(sessionId);
    }

    @EventListener
    public synchronized void disconnected(SessionDisconnectEvent event) {
        clearSession(event.getSessionId());
    }

    private void removePresence(Subscription subscription) {
        if (subscription != null && subscription.lease() != null) {
            try {
                presence.remove(subscription.userId(), subscription.roomId(), subscription.lease());
            } catch (RuntimeException ex) {
                // 세션은 이미 무효화했다. Redis 임대는 TTL로 만료되며 탈퇴 커밋을 실패로 표시하지 않는다.
                log.warn("채팅 구독 임대 정리 실패: 만료 시 자동 정리됩니다.");
            }
        }
    }

    @Scheduled(fixedDelay = 10000)
    public synchronized void renewPresence() {
        subscriptions.forEach((sessionId, entries) -> {
            if (!validSession(sessionId)) {
                clearSession(sessionId);
                return;
            }
            entries.forEach((id, subscription) -> {
                if (subscription.lease() != null
                        && !revoked.getOrDefault(sessionId, java.util.Set.of()).contains(id)) {
                    presence.renew(subscription.userId(), subscription.roomId(), subscription.lease());
                }
            });
        });
    }

    @Override
    public synchronized Message<?> preSend(Message<?> message, MessageChannel channel) {
        var accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) throw new AccessDeniedException("STOMP 프레임이 필요합니다.");
        var command = accessor.getCommand();
        if (command == StompCommand.CONNECT) {
            String header = accessor.getFirstNativeHeader("Authorization");
            if (header == null || !header.startsWith("Bearer ") || !jwt.isAccessToken(header.substring(7))) {
                throw new AccessDeniedException("유효한 Access JWT가 필요합니다.");
            }
            String token = header.substring(7);
            String email = jwt.getEmailFromToken(token);
            if (!chats.requireUser(email).getId().equals(jwt.getUserIdFromToken(token))) {
                throw new AccessDeniedException("유효하지 않은 계정의 토큰입니다.");
            }
            accessor.setUser(new ChatPrincipal(email, token));
            if (accessor.getSessionId() != null) sessions.put(accessor.getSessionId(), accessor.getUser());
            accessor.removeNativeHeader("Authorization");
            return message;
        }
        if (command == StompCommand.DISCONNECT) {
            if (accessor.getSessionId() != null) clearSession(accessor.getSessionId());
            return message;
        }
        if (!valid(accessor.getUser())) throw new AccessDeniedException("인증이 만료되었습니다. 재접속하세요.");
        if (accessor.getSessionId() != null && !validSession(accessor.getSessionId()))
            throw new AccessDeniedException("무효화된 세션입니다. 재접속하세요.");
        chats.requireUser(accessor.getUser().getName());
        if (command == StompCommand.SEND || command == StompCommand.SUBSCRIBE) {
            String destination = accessor.getDestination();
            if (command == StompCommand.SUBSCRIBE && ("/user/queue/chat-errors".equals(destination)
                    || "/user/queue/chat-rooms".equals(destination))) return message;
            var matcher = (command == StompCommand.SEND ? SEND : SUBSCRIBE)
                    .matcher(destination == null ? "" : destination);
            if (!matcher.matches()) throw new AccessDeniedException("허용되지 않은 destination입니다.");
            Long memberId = chats.requireMember(Long.valueOf(matcher.group(1)), accessor.getUser().getName());
            if (command == StompCommand.SUBSCRIBE) {
                Long roomId = Long.valueOf(matcher.group(1));
                chats.requireVisibleMember(roomId, accessor.getUser().getName());
                if (accessor.getSessionId() != null && accessor.getSubscriptionId() != null) {
                    if (revoked.getOrDefault(accessor.getSessionId(), java.util.Set.of()).contains(accessor.getSubscriptionId()))
                        throw new AccessDeniedException("새 subscription ID로 재구독하세요.");
                    String lease = destination.endsWith("/read") || memberId == null ? null : UUID.randomUUID().toString();
                    var subscription = new Subscription(roomId, memberId, lease);
                    var previous = subscriptions.computeIfAbsent(accessor.getSessionId(), key -> new ConcurrentHashMap<>())
                            .put(accessor.getSubscriptionId(), subscription);
                    removePresence(previous);
                    if (lease != null) presence.renew(memberId, roomId, lease);
                }
            }
        } else if (command == StompCommand.UNSUBSCRIBE) {
            if (accessor.getSessionId() != null && accessor.getSubscriptionId() != null) {
                removeSubscription(accessor.getSessionId(), accessor.getSubscriptionId());
            }
        } else if (command != null) {
            throw new AccessDeniedException("허용되지 않은 STOMP 명령입니다.");
        }
        return message;
    }

    @Override
    public synchronized void afterSendCompletion(Message<?> message, MessageChannel channel, boolean sent, Exception error) {
        if (sent && error == null) return;
        var accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor != null && accessor.getCommand() == StompCommand.SUBSCRIBE
                && accessor.getSessionId() != null && accessor.getSubscriptionId() != null) {
            removeSubscription(accessor.getSessionId(), accessor.getSubscriptionId());
        }
    }

    private void removeSubscription(String sessionId, String subscriptionId) {
        var entries = subscriptions.get(sessionId);
        if (entries != null) {
            removePresence(entries.remove(subscriptionId));
            if (entries.isEmpty()) subscriptions.remove(sessionId);
        }
        var revokedIds = revoked.get(sessionId);
        if (revokedIds != null) revokedIds.remove(subscriptionId);
    }

}
