package com.finders.domain.chat;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    interface UnreadTotal {
        Long getRoomId();
        long getUnreadCount();
    }

    @org.springframework.data.jpa.repository.Query("select m.roomId as roomId, count(m) as unreadCount "
            + "from ChatMessage m, ChatRoom r where m.roomId = r.id and r.id in :roomIds "
            + "and m.senderId <> :userId and ((r.creatorId = :userId "
            + "and m.id > coalesce(r.creatorLastReadMessageId, 0)) or (r.recipientId = :userId "
            + "and m.id > coalesce(r.recipientLastReadMessageId, 0))) group by m.roomId")
    List<UnreadTotal> countUnreadForRooms(
            @org.springframework.data.repository.query.Param("roomIds") List<Long> roomIds,
            @org.springframework.data.repository.query.Param("userId") Long userId);

    /** Unread messages across every room the user belongs to: the APNs badge number for that user. */
    @org.springframework.data.jpa.repository.Query("select count(m) from ChatMessage m, ChatRoom r "
            + "where m.roomId = r.id and m.senderId <> :userId and ((r.creatorId = :userId "
            + "and m.id > coalesce(r.creatorLastReadMessageId, 0)) or (r.recipientId = :userId "
            + "and m.id > coalesce(r.recipientLastReadMessageId, 0)))")
    long countUnreadForUser(@org.springframework.data.repository.query.Param("userId") Long userId);

    boolean existsByIdAndRoomId(Long id, Long roomId);
    List<ChatMessage> findByRoomIdAndIdLessThanOrderByIdDesc(Long roomId, Long beforeId, Pageable pageable);
}
