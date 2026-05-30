package com.finders.domain.lostitem.repository;

import com.finders.domain.lostitem.domain.LostItemComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LostItemCommentRepository extends JpaRepository<LostItemComment, Long> {

    List<LostItemComment> findByLostItemIdOrderByCreatedAtAsc(Long lostItemId);

    Optional<LostItemComment> findByIdAndLostItemId(Long id, Long lostItemId);

    void deleteByLostItemId(Long lostItemId);
}
