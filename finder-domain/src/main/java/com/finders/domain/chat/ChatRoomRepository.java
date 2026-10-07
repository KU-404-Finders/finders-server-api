package com.finders.domain.chat;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {
    // Both send and read use this lock: IDs within a room cannot commit out of order.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ChatRoom r where r.id = :roomId")
    Optional<ChatRoom> findByIdForUpdate(@Param("roomId") Long roomId);

    @Query("select r from ChatRoom r where (r.creatorId = :userId and r.creatorHiddenAt is null) "
            + "or (r.recipientId = :userId and r.recipientHiddenAt is null) order by r.id desc")
    Slice<ChatRoom> findVisibleRooms(@Param("userId") Long userId, Pageable pageable);

    @Query("select r.id from ChatRoom r where (r.creatorId = :a and r.recipientId = :b) "
            + "or (r.creatorId = :b and r.recipientId = :a) order by r.id asc")
    List<Long> findPairRoomIds(@Param("a") Long a, @Param("b") Long b, Pageable pageable);
}
