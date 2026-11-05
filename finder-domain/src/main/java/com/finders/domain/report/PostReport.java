package com.finders.domain.report;

import com.finders.common.enums.*;
import com.finders.common.dto.report.ReportResponse;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "post_reports", uniqueConstraints = @UniqueConstraint(name = "uk_report_actor_post",
        columnNames = {"reporter_id", "post_type", "post_id"}), indexes = {
        @Index(name = "idx_reports_actor_id", columnList = "reporter_id,id DESC"),
        @Index(name = "idx_reports_status_id", columnList = "status,id DESC")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostReport {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "reporter_id", nullable = false) private Long reporterId;
    @Column(name = "reported_user_id", nullable = false) private Long reportedUserId;
    @Enumerated(EnumType.STRING) @Column(name = "post_type", nullable = false, length = 10) private PostType postType;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "post_title", nullable = false, length = 100) private String postTitle;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) private ReportReason reason;
    @Column(length = 1000) private String detail;
    @Column(nullable = false, length = 20) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Enumerated(EnumType.STRING) @Column(name = "processed_action", length = 30) private AdminReportAction processedAction;
    @Column(name = "processed_by") private Long processedBy;
    @Column(name = "processed_at") private Instant processedAt;
    @Column(name = "processing_note", length = 1000) private String processingNote;

    public void process(AdminReportAction action, Long adminId, String note) {
        this.status = action == AdminReportAction.DISMISS_REPORT ? "DISMISSED" : "ACTION_TAKEN";
        this.processedAction = action; this.processedBy = adminId; this.processingNote = note;
        this.processedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public PostReport(Long reporterId, Long reportedUserId, PostType type, Long postId,
                      String postTitle, ReportReason reason, String detail) {
        this.reporterId = reporterId; this.reportedUserId = reportedUserId;
        this.postType = type; this.postId = postId; this.postTitle = postTitle;
        this.reason = reason; this.detail = detail; this.status = "RECEIVED";
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public ReportResponse response() {
        return new ReportResponse(id, postType, postId, postTitle, reportedUserId,
                reason, reason.getLabel(), detail, status, createdAt);
    }
}
