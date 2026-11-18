package com.finders.domain.user.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AccessLevel;
import java.time.Instant;

/** 회원 FK를 두지 않아 탈퇴 트랜잭션 이후에도 외부 데이터 정리를 재시도한다. */
@Entity
@Table(name = "withdrawal_cleanup", indexes = @Index(name = "idx_withdrawal_cleanup_due", columnList = "next_attempt_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WithdrawalCleanup {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, length = 10) private String kind;
    @Column(name = "target_id", nullable = false) private Long targetId;
    @Column(name = "image_url", length = 500) private String imageUrl;
    @Column(name = "next_attempt_at", nullable = false) private Instant nextAttemptAt;
    public static WithdrawalCleanup item(String kind, Long id, String image) {
        var work = new WithdrawalCleanup();
        work.kind = kind; work.targetId = id; work.imageUrl = image; work.nextAttemptAt = Instant.now();
        return work;
    }
    public static WithdrawalCleanup account(Long id) { return item("ACCOUNT", id, null); }
    public void retryLater() { nextAttemptAt = Instant.now().plusSeconds(60); }
}
