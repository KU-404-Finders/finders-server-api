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
import org.springframework.context.ApplicationEventPublisher;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {
    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    public record RoomView(Long id, Long creatorId, Long recipientId, Instant createdAt) {
        static RoomView of(ChatRoom room) {
            return new RoomView(room.getId(), room.getCreatorId(), room.getRecipientId(), room.getCreatedAt());
        }
    }
    public record MessageView(Long id, Long roomId, Long senderId, String content, Instant createdAt, int unreadCount) {
        static MessageView of(ChatMessage message, ChatRoom room) {
            return new MessageView(message.getId(), message.getRoomId(), message.getSenderId(),
                    message.getContent(), message.getCreatedAt(), room.unreadCount(message));
        }
    }

    public record ReadStateView(Long roomId, Long creatorId, Long recipientId,
                                Long creatorLastReadMessageId, Long recipientLastReadMessageId) {
        static ReadStateView of(ChatRoom room) {
            return new ReadStateView(room.getId(), room.getCreatorId(), room.getRecipientId(),
                    room.getCreatorLastReadMessageId(), room.getRecipientLastReadMessageId());
        }
    }

    public record ReadReceipt(Long roomId, Long readerId, Long lastReadMessageId) {}

    public User requireUser(String email) {
        return users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
    }

    public Long requireMember(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        memberRoom(roomId, userId, false);
        return userId;
    }

    public void requireVisibleMember(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        ChatRoom room = memberRoom(roomId, userId, false);
        boolean hidden = room.getCreatorId().equals(userId)
                ? room.getCreatorHiddenAt() != null : room.getRecipientHiddenAt() != null;
        if (hidden) throw new AccessDeniedException("나간 채팅방입니다. 재입장 후 구독하세요.");
    }

    private ChatRoom memberRoom(Long roomId, Long userId, boolean lock) {
        ChatRoom room = (lock ? rooms.findByIdForUpdate(roomId) : rooms.findById(roomId))
                .orElseThrow(() -> new AccessDeniedException("채팅방에 접근할 수 없습니다."));
        if (!room.contains(userId)) throw new AccessDeniedException("채팅방에 접근할 수 없습니다.");
        return room;
    }

    public ReadStateView readState(Long roomId, String email) {
        return ReadStateView.of(memberRoom(roomId, requireUser(email).getId(), false));
    }

    @Transactional
    public ReadReceipt markRead(Long roomId, String email, Long lastReadMessageId) {
        Long userId = requireUser(email).getId();
        ChatRoom room = memberRoom(roomId, userId, true);
        if (lastReadMessageId == null || lastReadMessageId < 1
                || !messages.existsByIdAndRoomId(lastReadMessageId, roomId)) {
            throw new IllegalArgumentException("이 채팅방에 존재하는 메시지 ID가 필요합니다.");
        }
        // Never regress on duplicate/delayed requests from another device.
        return new ReadReceipt(roomId, userId, room.advanceRead(userId, lastReadMessageId));
    }

    @Transactional
    public RoomView create(String email, Long recipientId) {
        Long userId = requireUser(email).getId();
        if (recipientId == null || recipientId.equals(userId) || !users.existsById(recipientId)) {
            throw new IllegalArgumentException("다른 회원의 유효한 ID가 필요합니다.");
        }
        // Lock an existing shared row before lookup: even simultaneous A->B/B->A serialize.
        users.findByIdForChatCreation(Math.min(userId, recipientId))
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 회원입니다."));
        var existing = rooms.findPairRoomIds(userId, recipientId, PageRequest.of(0, 1));
        ChatRoom room;
        if (existing.isEmpty()) {
            room = rooms.save(new ChatRoom(userId, recipientId));
            notifyBoth(room);
        } else {
            room = memberRoom(existing.getFirst(), userId, true);
            room.claimPair();
            room.showFor(userId); // Reopening must not unhide the peer's list without a new message.
            events.publishEvent(new ChatRoomListChanged(room.getId(), List.of(email)));
        }
        return RoomView.of(room);
    }

    @Transactional
    public void leave(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        memberRoom(roomId, userId, true).hideFor(userId);
        events.publishEvent(new ChatSubscriptionRevoked(email, roomId));
        events.publishEvent(new ChatRoomListChanged(roomId, List.of(email)));
    }

    private void notifyBoth(ChatRoom room) {
        var emails = users.findAllById(List.of(room.getCreatorId(), room.getRecipientId()))
                .stream().map(User::getEmail).toList();
        events.publishEvent(new ChatRoomListChanged(room.getId(), emails));
    }

    public List<RoomView> list(String email, int page) {
        if (page < 0) throw new IllegalArgumentException("page는 0 이상이어야 합니다.");
        Long userId = requireUser(email).getId();
        return rooms.findVisibleRooms(userId, PageRequest.of(page, 50))
                .stream().map(RoomView::of).toList();
    }

    public List<MessageView> history(Long roomId, String email, Long beforeId, int size) {
        ChatRoom room = memberRoom(roomId, requireUser(email).getId(), false);
        if (size < 1 || size > 100 || (beforeId != null && beforeId < 1)) {
            throw new IllegalArgumentException("size는 1~100, beforeId는 양수여야 합니다.");
        }
        return messages.findByRoomIdAndIdLessThanOrderByIdDesc(roomId,
                beforeId == null ? Long.MAX_VALUE : beforeId, PageRequest.of(0, size))
                .stream().map(message -> MessageView.of(message, room)).toList();
    }

    @Transactional
    public MessageView send(Long roomId, String email, String content) {
        Long userId = requireUser(email).getId();
        ChatRoom room = memberRoom(roomId, userId, true);
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException("메시지는 공백이 아닌 1~2000자여야 합니다.");
        }
        var saved = messages.save(new ChatMessage(roomId, userId, content));
        room.showForBoth();
        notifyBoth(room);
        return MessageView.of(saved, room);
    }
}
