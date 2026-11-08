package com.finders.common.dto.admin;

import com.finders.common.enums.*;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;

public final class AdminDtos {
    private AdminDtos() {}
    public record PageResult<T>(List<T> items, int page, int size, boolean hasNext) {}
    public record Dashboard(long pendingReportCount, long userCount, long lostPostCount, long foundPostCount) {}
    public record ProcessReportRequest(@NotNull AdminReportAction action, @Size(max = 1000) String note) {}
    public record SuspensionRequest(@NotNull Boolean suspended, @Size(max = 1000) String reason) {}
    public record UserView(Long id, String email, String name, String role, boolean suspended,
                           String suspensionReason, Instant suspendedAt, LocalDateTime createdAt) {}
    public record ReportView(Long id, Long reporterId, String reporterName, Long reportedUserId,
                             String reportedUserName, PostType postType, Long postId, String postTitle,
                             String reason, ReportReason reasonCode, String detail, String status,
                             boolean isProcessed, String processedAction, AdminReportAction action,
                             Long processedBy, Instant processedAt, String processingNote, Instant createdAt) {}
    public record PostView(PostType postType, Long id, String title, String content, Long userId, String userName,
                           String imageUrl, String itemStatus, LocalDateTime createdAt) {}
    public record AuditView(Long id, Long adminId, String action, String targetType, Long targetId,
                            PostType postType, String note, Instant createdAt) {}
}
