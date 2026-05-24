package com.finders.domain.lostitem.repository;

import com.finders.domain.lostitem.domain.LostItemComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LostItemCommentRepository extends JpaRepository<LostItemComment, Long> {

    List<LostItemComment> findByLostItemIdOrderByCreatedAtAsc(Long lostItemId);
}
