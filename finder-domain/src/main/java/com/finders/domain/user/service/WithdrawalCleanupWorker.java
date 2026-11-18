package com.finders.domain.user.service;

import com.finders.domain.user.repository.WithdrawalCleanupRepository;
import com.finders.domain.user.domain.WithdrawalCleanup;
import com.finders.domain.match.service.ItemMatchJobService;
import com.finders.external.storage.ObjectStorageService;
import com.finders.external.redis.service.RedisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Instant;

@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawalCleanupWorker {
    private final WithdrawalCleanupRepository jobs;
    private final ObjectStorageService storage;
    private final ItemMatchJobService matches;
    private final RedisService redis;

    @Scheduled(fixedDelay = 10000)
    public void clean() {
        for (WithdrawalCleanup work : jobs.findTop50ByNextAttemptAtBeforeOrderByIdAsc(Instant.now())) {
            try {
                if ("ACCOUNT".equals(work.getKind())) {
                    redis.deleteValues("RT:USER:" + work.getTargetId());
                } else {
                    storage.deleteIfExists(work.getImageUrl());
                    if ("LOST".equals(work.getKind())) {
                        matches.deleteLostItemMatchJob(work.getTargetId());
                        matches.rescheduleSearchingFoundItemMatches();
                    } else {
                        matches.deleteFoundItemMatchJob(work.getTargetId());
                        matches.rescheduleSearchingLostItemMatches();
                    }
                }
                jobs.deleteById(work.getId());
            } catch (RuntimeException ex) {
                // URL, 이메일, 토큰 및 외부 예외 본문을 로그에 남기지 않는다.
                log.warn("탈퇴 데이터 정리 재시도: jobId={}", work.getId());
                work.retryLater();
                jobs.save(work);
            }
        }
    }
}
