package com.finders.domain.chat;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import com.finders.common.enums.ChatPostType;

@Entity
@Table(name = "chat_rooms", uniqueConstraints = @UniqueConstraint(name = "uk_chat_room_post_pair",
        columnNames = {"post_type", "post_id", "participant_low_id", "participant_high_id"}), indexes = {
        @Index(name = "idx_chat_rooms_creator_activity", columnList = "creator_id,last_activity_at DESC,id DESC"),
        @Index(name = "idx_chat_rooms_recipient_activity", columnList = "recipient_id,last_activity_at DESC,id DESC")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "creator_id", nullable = false)
    private Long creatorId;
    @Column(name = "recipient_id", nullable = false)
    private Long recipientId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // Nullable only for rooms created before post-based chat was introduced.
    @Enumerated(EnumType.STRING)
    @Column(name = "post_type", length = 10)
    private ChatPostType postType;
    @Column(name = "post_id")
    private Long postId;
    @Column(name = "post_title", length = 100)
    private String postTitle;
    @Column(name = "last_message_id")
    private Long lastMessageId;
    @Column(name = "last_message", length = 2000)
    private String lastMessage;
    @Column(name = "last_message_at")
    private Instant lastMessageAt;
    @Column(name = "last_message_sender_id")
    private Long lastMessageSenderId;
    @Column(name = "last_activity_at")
    private Instant lastActivityAt;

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
        this.lastActivityAt = createdAt;
        claimPair();
    }

    public ChatRoom(Long creatorId, Long recipientId, ChatPostType postType, Long postId, String postTitle) {
        this(creatorId, recipientId);
        this.postType = postType;
        this.postId = postId;
        this.postTitle = postTitle;
    }

    public void recordMessage(ChatMessage message) {
        lastMessageId = message.getId();
        lastMessage = message.getContent();
        lastMessageAt = message.getCreatedAt();
        lastMessageSenderId = message.getSenderId();
        lastActivityAt = message.getCreatedAt();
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
