package com.finders.domain.founditem.repository;

import com.finders.domain.founditem.domain.FoundItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FoundItemRepository extends JpaRepository<FoundItem, Long> {
}
