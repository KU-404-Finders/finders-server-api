package com.finders.domain.founditem.repository;

import com.finders.domain.founditem.domain.FoundItemComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FoundItemCommentRepository extends JpaRepository<FoundItemComment, Long> {

    List<FoundItemComment> findByFoundItemIdOrderByCreatedAtAsc(Long foundItemId);
}
