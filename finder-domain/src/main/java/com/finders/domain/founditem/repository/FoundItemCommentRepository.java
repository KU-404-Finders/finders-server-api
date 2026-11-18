package com.finders.domain.founditem.repository;

import com.finders.domain.founditem.domain.FoundItemComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FoundItemCommentRepository extends JpaRepository<FoundItemComment, Long> {

    List<FoundItemComment> findByFoundItemIdOrderByCreatedAtAsc(Long foundItemId);

    Optional<FoundItemComment> findByIdAndFoundItemId(Long id, Long foundItemId);

    void deleteByUser_Id(Long userId);

    void deleteByFoundItemId(Long foundItemId);
}
