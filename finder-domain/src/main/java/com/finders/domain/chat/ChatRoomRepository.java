package com.finders.domain.chat;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {
    Slice<ChatRoom> findByCreatorIdOrRecipientIdOrderByIdDesc(Long creatorId, Long recipientId, Pageable pageable);
}
