package com.finders.common.dto.report;

import com.finders.common.enums.*;
import java.time.Instant;

public record ReportResponse(Long id, PostType postType, Long postId, String postTitle,
        Long reportedUserId, ReportReason reason, String reasonLabel, String detail,
        String status, Instant createdAt) {}
