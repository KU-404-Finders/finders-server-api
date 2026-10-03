package com.finders.domain.chat;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "chat_rooms", uniqueConstraints = @UniqueConstraint(name = "uk_chat_room_pair",
        columnNames = {"participant_low_id", "participant_high_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long creatorId;
    @Column(nullable = false)
    private Long recipientId;
    @Column(nullable = false)
    private Instant createdAt;

    // Nullable for existing rooms; legacy duplicates are preserved rather than deleted.
    @Column(name = "participant_low_id")
    private Long participantLowId;
    @Column(name = "participant_high_id")
    private Long participantHighId;
    @Column(name = "creator_hidden_at")
    private Instant creatorHiddenAt;
    @Column(name = "recipient_hidden_at")
    private Instant recipientHiddenAt;

    // Nullable so existing rooms can be migrated without inventing read receipts.
    @Column(name = "creator_last_read_message_id")
    private Long creatorLastReadMessageId;
    @Column(name = "recipient_last_read_message_id")
    private Long recipientLastReadMessageId;

    public ChatRoom(Long creatorId, Long recipientId) {
        this.creatorId = creatorId;
        this.recipientId = recipientId;
        this.createdAt = Instant.now();
        claimPair();
    }

    public void claimPair() {
        participantLowId = Math.min(creatorId, recipientId);
        participantHighId = Math.max(creatorId, recipientId);
    }

    public void hideFor(Long userId) {
        if (creatorId.equals(userId)) creatorHiddenAt = Instant.now();
        else if (recipientId.equals(userId)) recipientHiddenAt = Instant.now();
        else throw new IllegalArgumentException("채팅방 참여자가 아닙니다.");
    }

    public void showFor(Long userId) {
        if (creatorId.equals(userId)) creatorHiddenAt = null;
        else if (recipientId.equals(userId)) recipientHiddenAt = null;
        else throw new IllegalArgumentException("채팅방 참여자가 아닙니다.");
    }

    public void showForBoth() {
        creatorHiddenAt = null;
        recipientHiddenAt = null;
    }

    public boolean contains(Long userId) {
        return creatorId.equals(userId) || recipientId.equals(userId);
    }

    public Long lastReadBy(Long userId) {
        if (creatorId.equals(userId)) return creatorLastReadMessageId;
        if (recipientId.equals(userId)) return recipientLastReadMessageId;
        throw new IllegalArgumentException("채팅방 참여자가 아닙니다.");
    }

    public Long advanceRead(Long userId, Long messageId) {
        Long current = lastReadBy(userId);
        Long next = current == null ? messageId : Math.max(current, messageId);
        if (creatorId.equals(userId)) creatorLastReadMessageId = next;
        else recipientLastReadMessageId = next;
        return next;
    }

    public int unreadCount(ChatMessage message) {
        Long otherId = creatorId.equals(message.getSenderId()) ? recipientId : creatorId;
        Long lastRead = lastReadBy(otherId);
        return lastRead != null && message.getId() <= lastRead ? 0 : 1;
    }
}
