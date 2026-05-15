package com.finders.domain.lostitem.repository;

import com.finders.domain.lostitem.domain.LostItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LostItemRepository extends JpaRepository<LostItem, Long> {
}
