package com.finders.domain.admin;

import com.finders.common.enums.PostType;
import com.finders.common.dto.admin.AdminDtos.AuditView;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "admin_audit_logs", indexes = @Index(name = "idx_admin_audit_id", columnList = "admin_id,id DESC"))
@Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminAudit {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "admin_id", nullable = false) private Long adminId;
    @Column(nullable = false, length = 40) private String action;
    @Column(name = "target_type", nullable = false, length = 20) private String targetType;
    @Column(name = "target_id", nullable = false) private Long targetId;
    @Enumerated(EnumType.STRING) @Column(name = "post_type", length = 10) private PostType postType;
    @Column(length = 1000) private String note;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    public AdminAudit(Long adminId, String action, String targetType, Long targetId, PostType postType, String note) {
        this.adminId = adminId; this.action = action; this.targetType = targetType; this.targetId = targetId;
        this.postType = postType; this.note = note; this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
    public AuditView response() { return new AuditView(id, adminId, action, targetType, targetId, postType, note, createdAt); }
}
