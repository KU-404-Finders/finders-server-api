package com.finders.domain.lostitem.repository;

import com.finders.common.enums.ItemStatus;
import com.finders.domain.lostitem.domain.LostItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface LostItemRepository extends JpaRepository<LostItem, Long> {

    long countByUser_Id(Long userId);

    List<LostItem> findByItemStatusOrderByCreatedAtDesc(ItemStatus itemStatus);

    List<LostItem> findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            ItemStatus itemStatus,
            LocalDateTime createdAtFrom
    );

    List<LostItem> findByUser_IdOrderByCreatedAtDesc(Long userId);
}