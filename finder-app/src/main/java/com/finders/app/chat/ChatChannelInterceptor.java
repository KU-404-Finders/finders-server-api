package com.finders.app.chat;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.domain.chat.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.access.AccessDeniedException;
import java.security.Principal;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
@RequiredArgsConstructor
public class ChatChannelInterceptor implements ChannelInterceptor {
    private final JwtProvider jwt;
    private final ChatService chats;
    private final ConcurrentHashMap<String, Principal> sessions = new ConcurrentHashMap<>();
    private static final Pattern SEND = Pattern.compile("/app/chat/rooms/([1-9][0-9]*)/(?:messages|read)");
    private static final Pattern SUBSCRIBE = Pattern.compile("/topic/chat/rooms/([1-9][0-9]*)(?:/read)?");

    // Never expose the token via Principal#toString or outbound headers.
    private static final class ChatPrincipal implements Principal {
        private final String email;
        private final String token;
        ChatPrincipal(String email, String token) { this.email = email; this.token = token; }
        public String getName() { return email; }
    }

    public boolean valid(Principal principal) {
        return principal instanceof ChatPrincipal p && jwt.isAccessToken(p.token);
    }

    public boolean validSession(String sessionId) {
        return sessionId != null && valid(sessions.get(sessionId));
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        sessions.remove(event.getSessionId());
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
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
            chats.requireUser(email);
            accessor.setUser(new ChatPrincipal(email, token));
            if (accessor.getSessionId() != null) sessions.put(accessor.getSessionId(), accessor.getUser());
            accessor.removeNativeHeader("Authorization");
            return message;
        }
        if (command == StompCommand.DISCONNECT) {
            if (accessor.getSessionId() != null) sessions.remove(accessor.getSessionId());
            return message;
        }
        if (!valid(accessor.getUser())) throw new AccessDeniedException("인증이 만료되었습니다. 재접속하세요.");
        if (command == StompCommand.SEND || command == StompCommand.SUBSCRIBE) {
            String destination = accessor.getDestination();
            if (command == StompCommand.SUBSCRIBE && ("/user/queue/chat-errors".equals(destination)
                    || "/user/queue/chat-rooms".equals(destination))) return message;
            var matcher = (command == StompCommand.SEND ? SEND : SUBSCRIBE)
                    .matcher(destination == null ? "" : destination);
            if (!matcher.matches()) throw new AccessDeniedException("허용되지 않은 destination입니다.");
            chats.requireMember(Long.valueOf(matcher.group(1)), accessor.getUser().getName());
        } else if (command != null && command != StompCommand.UNSUBSCRIBE) {
            throw new AccessDeniedException("허용되지 않은 STOMP 명령입니다.");
        }
        return message;
    }
}
