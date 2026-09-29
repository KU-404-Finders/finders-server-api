package com.finders.domain.chat;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.PageRequest;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {
    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final UserRepository users;

    public record RoomView(Long id, Long creatorId, Long recipientId, Instant createdAt) {
        static RoomView of(ChatRoom room) {
            return new RoomView(room.getId(), room.getCreatorId(), room.getRecipientId(), room.getCreatedAt());
        }
    }
    public record MessageView(Long id, Long roomId, Long senderId, String content, Instant createdAt) {
        static MessageView of(ChatMessage message) {
            return new MessageView(message.getId(), message.getRoomId(), message.getSenderId(),
                    message.getContent(), message.getCreatedAt());
        }
    }

    public User requireUser(String email) {
        return users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
    }

    public Long requireMember(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        ChatRoom room = rooms.findById(roomId)
                .orElseThrow(() -> new AccessDeniedException("채팅방에 접근할 수 없습니다."));
        if (!room.contains(userId)) throw new AccessDeniedException("채팅방에 접근할 수 없습니다.");
        return userId;
    }

    @Transactional
    public RoomView create(String email, Long recipientId) {
        Long userId = requireUser(email).getId();
        if (recipientId == null || recipientId.equals(userId) || !users.existsById(recipientId)) {
            throw new IllegalArgumentException("다른 회원의 유효한 ID가 필요합니다.");
        }
        return RoomView.of(rooms.save(new ChatRoom(userId, recipientId)));
    }

    public List<RoomView> list(String email, int page) {
        if (page < 0) throw new IllegalArgumentException("page는 0 이상이어야 합니다.");
        Long userId = requireUser(email).getId();
        return rooms.findByCreatorIdOrRecipientIdOrderByIdDesc(userId, userId, PageRequest.of(page, 50))
                .stream().map(RoomView::of).toList();
    }

    public List<MessageView> history(Long roomId, String email, Long beforeId, int size) {
        requireMember(roomId, email);
        if (size < 1 || size > 100 || (beforeId != null && beforeId < 1)) {
            throw new IllegalArgumentException("size는 1~100, beforeId는 양수여야 합니다.");
        }
        return messages.findByRoomIdAndIdLessThanOrderByIdDesc(roomId,
                beforeId == null ? Long.MAX_VALUE : beforeId, PageRequest.of(0, size))
                .stream().map(MessageView::of).toList();
    }

    @Transactional
    public MessageView send(Long roomId, String email, String content) {
        Long userId = requireMember(roomId, email);
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException("메시지는 공백이 아닌 1~2000자여야 합니다.");
        }
        return MessageView.of(messages.save(new ChatMessage(roomId, userId, content)));
    }
}
