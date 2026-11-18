package com.finders.domain.lostitem.repository;

import com.finders.common.enums.ItemStatus;
import com.finders.domain.lostitem.domain.LostItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface LostItemRepository extends JpaRepository<LostItem, Long> {

    @org.springframework.data.jpa.repository.Query("select p.id from LostItem p where p.id in :ids and p.user.id in :authors")
    List<Long> findHiddenPostIds(@org.springframework.data.repository.query.Param("ids") List<Long> ids,
            @org.springframework.data.repository.query.Param("authors") List<Long> authors);

    java.util.List<LostItem> findAllByUser_Id(Long userId);

    long countByUser_Id(Long userId);

    List<LostItem> findByItemStatusOrderByCreatedAtDesc(ItemStatus itemStatus);

    List<LostItem> findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            ItemStatus itemStatus,
            LocalDateTime createdAtFrom
    );

    List<LostItem> findByUser_IdOrderByCreatedAtDesc(Long userId);
}
