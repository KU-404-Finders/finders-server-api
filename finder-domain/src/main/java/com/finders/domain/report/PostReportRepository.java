package com.finders.domain.report;

import com.finders.common.enums.PostType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;
import java.util.Optional;

public interface PostReportRepository extends JpaRepository<PostReport, Long> {
    long countByStatus(String status);
    Slice<PostReport> findByStatusOrderByIdDesc(String status, Pageable pageable);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from PostReport r where r.id = :id")
    Optional<PostReport> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
    Optional<PostReport> findByReporterIdAndPostTypeAndPostId(Long reporterId, PostType postType, Long postId);
    Slice<PostReport> findByReporterIdOrderByIdDesc(Long reporterId, Pageable pageable);
}
