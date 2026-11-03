package com.finders.domain.report;

import com.finders.common.enums.PostType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;
import java.util.Optional;

public interface PostReportRepository extends JpaRepository<PostReport, Long> {
    Optional<PostReport> findByReporterIdAndPostTypeAndPostId(Long reporterId, PostType postType, Long postId);
    Slice<PostReport> findByReporterIdOrderByIdDesc(Long reporterId, Pageable pageable);
}
