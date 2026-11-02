package com.finders.domain.block;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "user_blocks", uniqueConstraints = @UniqueConstraint(name = "uk_user_block_pair",
        columnNames = {"blocker_id", "blocked_id"}), indexes = @Index(name = "idx_blocks_blocked", columnList = "blocked_id,blocker_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserBlock {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "blocker_id", nullable = false) private Long blockerId;
    @Column(name = "blocked_id", nullable = false) private Long blockedId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    public UserBlock(Long blockerId, Long blockedId) {
        this.blockerId = blockerId; this.blockedId = blockedId;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
