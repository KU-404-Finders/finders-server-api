package com.finders.domain.user.repository;

import com.finders.domain.user.domain.WithdrawalCleanup;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface WithdrawalCleanupRepository extends JpaRepository<WithdrawalCleanup, Long> {
    List<WithdrawalCleanup> findTop50ByNextAttemptAtBeforeOrderByIdAsc(Instant now);
}
