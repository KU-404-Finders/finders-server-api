package com.finders.domain.chat;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "chat_rooms")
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

    public ChatRoom(Long creatorId, Long recipientId) {
        this.creatorId = creatorId;
        this.recipientId = recipientId;
        this.createdAt = Instant.now();
    }

    public boolean contains(Long userId) {
        return creatorId.equals(userId) || recipientId.equals(userId);
    }
}
