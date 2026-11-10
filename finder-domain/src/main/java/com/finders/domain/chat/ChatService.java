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
import com.finders.common.enums.ChatPostType;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {
    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final UserRepository users;
    private final ApplicationEventPublisher events;
    private final ChatPostLookup posts;
    private final com.finders.domain.block.UserBlockService blocks;

    public record RoomView(Long id, Long creatorId, Long recipientId, Instant createdAt,
                           ChatPostType postType, Long postId, String postTitle, String roomName,
                           Long lastMessageId, String lastMessage, Instant lastMessageAt, Long lastMessageSenderId,
                           String otherUserName, long unreadMessageCount) {
        static RoomView of(ChatRoom room, String currentTitle, String otherUserName, long unreadMessageCount) {
            String title = currentTitle != null ? currentTitle : room.getPostTitle();
            return new RoomView(room.getId(), room.getCreatorId(), room.getRecipientId(), room.getCreatedAt(),
                    room.getPostType(), room.getPostId(), title, title != null ? title : "이전 채팅",
                    room.getLastMessageId(), room.getLastMessage(), room.getLastMessageAt(), room.getLastMessageSenderId(),
                    otherUserName, unreadMessageCount);
        }
    }
    public record MessageView(Long id, Long roomId, Long senderId, String content, Instant createdAt, int unreadCount,
                              ChatPostType postType, Long postId) {
        static MessageView of(ChatMessage message, ChatRoom room) {
            return new MessageView(message.getId(), message.getRoomId(), message.getSenderId(),
                    message.getContent(), message.getCreatedAt(), room.unreadCount(message), room.getPostType(), room.getPostId());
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
        var user = users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        if (user.isSuspended()) throw new AccessDeniedException("이용이 제한된 계정입니다.");
        return user;
    }

    public Long requireMember(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        var room = memberRoom(roomId, userId, false);
        blocks.requireCommunicationAllowed(room.getCreatorId(), room.getRecipientId());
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
        Long through = room.advanceRead(userId, lastReadMessageId);
        events.publishEvent(new ChatMessageRead(roomId, userId, through));
        return new ReadReceipt(roomId, userId, through);
    }

    @Transactional
    public RoomView create(String email, Long recipientId, ChatPostType postType, Long postId) {
        Long userId = requireUser(email).getId();
        if (recipientId == null || recipientId.equals(userId) || !users.existsById(recipientId)) {
            throw new IllegalArgumentException("다른 회원의 유효한 ID가 필요합니다.");
        }
        blocks.requireCommunicationAllowed(userId, recipientId);
        boolean legacy = postType == null && postId == null;
        if (!legacy && (postType == null || postId == null))
            throw new IllegalArgumentException("postType과 postId는 함께 전달해야 합니다.");
        var post = legacy ? null : posts.require(postType, postId);
        if (post != null && !post.ownerId().equals(userId) && !post.ownerId().equals(recipientId))
            throw new IllegalArgumentException("게시물 작성자가 대화 참여자여야 합니다.");
        // Lock an existing shared row before lookup: even simultaneous A->B/B->A serialize.
        users.findByIdForChatCreation(Math.min(userId, recipientId))
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 회원입니다."));
        var existing = legacy
                ? rooms.findLegacyPairRoomIds(userId, recipientId, PageRequest.of(0, 1))
                : rooms.findPostPairRoomIds(userId, recipientId, postType, postId, PageRequest.of(0, 1));
        ChatRoom room;
        if (existing.isEmpty()) {
            room = rooms.save(legacy ? new ChatRoom(userId, recipientId)
                    : new ChatRoom(userId, recipientId, postType, postId, post.title()));
            notifyBoth(room);
        } else {
            room = memberRoom(existing.getFirst(), userId, true);
            room.claimPair();
            room.showFor(userId); // Reopening must not unhide the peer's list without a new message.
            events.publishEvent(new ChatRoomListChanged(room.getId(), List.of(email)));
        }
        return roomViews(List.of(room), userId, post == null ? java.util.Map.of()
                : java.util.Map.of(new ChatPostLookup.Key(postType, postId), post.title())).getFirst();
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
        var visible = rooms.findVisibleRooms(userId, PageRequest.of(page, 50)).getContent();
        var titles = posts.titles(visible);
        return roomViews(visible, userId, titles);
    }

    public RoomView detail(Long roomId, String email) {
        Long userId = requireUser(email).getId();
        ChatRoom room = memberRoom(roomId, userId, false);
        return roomViews(List.of(room), userId, posts.titles(List.of(room))).getFirst();
    }

    // Batch names and unread counts for the page; do not load entire message histories.
    private List<RoomView> roomViews(List<ChatRoom> page, Long userId,
                                     java.util.Map<ChatPostLookup.Key, String> titles) {
        if (page.isEmpty()) return List.of();
        var otherIds = page.stream().map(r -> r.getCreatorId().equals(userId)
                ? r.getRecipientId() : r.getCreatorId()).distinct().toList();
        var names = new java.util.HashMap<Long, String>();
        users.findAllById(otherIds).forEach(u -> names.put(u.getId(), u.getName()));
        var counts = new java.util.HashMap<Long, Long>();
        messages.countUnreadForRooms(page.stream().map(ChatRoom::getId).toList(), userId)
                .forEach(c -> counts.put(c.getRoomId(), c.getUnreadCount()));
        return page.stream().map(room -> {
            Long otherId = room.getCreatorId().equals(userId) ? room.getRecipientId() : room.getCreatorId();
            return RoomView.of(room, titles.get(new ChatPostLookup.Key(room.getPostType(), room.getPostId())),
                    names.getOrDefault(otherId, "탈퇴한 사용자"), counts.getOrDefault(room.getId(), 0L));
        }).toList();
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
        blocks.requireCommunicationAllowed(room.getCreatorId(), room.getRecipientId());
        if (content == null || content.isBlank() || content.length() > 2000) {
            throw new IllegalArgumentException(
                    "메시지는 공백이 아닌 1~2000자여야 합니다."
            );
        }

        var saved = messages.save(new ChatMessage(roomId, userId, content));

        room.recordMessage(saved);
        room.showForBoth();
        notifyBoth(room);

        Long recipientId = room.getCreatorId().equals(userId)
                ? room.getRecipientId()
                : room.getCreatorId();

        events.publishEvent(new ChatMessageSent(
                saved.getId(),
                room.getId(),
                userId,
                recipientId,
                saved.getContent(),
                messages.countUnreadForUser(recipientId)
        ));

        return MessageView.of(saved, room);
    }
}
