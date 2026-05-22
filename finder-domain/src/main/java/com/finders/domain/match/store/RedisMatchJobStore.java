package com.finders.domain.match.store;

import com.finders.common.enums.MatchJobPhase;
import com.finders.external.redis.service.RedisJsonService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * MatchJobStore의 Redis 구현.
 *
 * 게시글 ID마다 "매칭 작업 상태 메모장"을 Redis에 둡니다.
 * - 상태 키: finders:match:found:{id}  또는  finders:match:lost:{id}
 * - 락 키:   위 키 + ":lock"  (동시에 두 워커가 같은 ID 계산하는 것 방지)
 */
@Component
@RequiredArgsConstructor
public class RedisMatchJobStore implements MatchJobStore {

    /** 스냅샷/결과 보관 기간 (30일 후 자동 삭제) */
    private static final Duration JOB_TTL = Duration.ofDays(30);
    /** 워커가 죽어도 락이 영원히 남지 않게 하는 TTL */
    private static final Duration WORKER_LOCK_TTL = Duration.ofMinutes(5);
    private static final String LOCK_VALUE = "1";

    private final RedisJsonService redisJsonService;

    @Override
    public Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId) {
        return redisJsonService.getJson(stateKey(type, itemId), MatchJobSnapshot.class);
    }

    /**
     * 스케줄 시점: "이 ID 매칭 작업 예약됨"을 Redis에 PENDING으로 기록.
     * 이미 RUNNING이면 false → 중복 submit 방지.
     */
    @Override
    public boolean preparePending(MatchJobItemType type, Long itemId) {
        Optional<MatchJobSnapshot> existing = find(type, itemId);
        if (existing.isPresent() && existing.get().getPhase() == MatchJobPhase.RUNNING) {
            return false;
        }
        redisJsonService.setJson(stateKey(type, itemId), MatchJobSnapshot.pending(), JOB_TTL);
        return true;
    }

    /**
     * 워커가 계산 직전: PENDING(또는 FAILED 재시도) → RUNNING.
     * 이미 COMPLETED/RUNNING이면 false (다른 스레드가 처리 중이거나 이미 끝남).
     */
    @Override
    public boolean tryStartRunning(MatchJobItemType type, Long itemId) {
        Optional<MatchJobSnapshot> existing = find(type, itemId);
        if (existing.isEmpty()) {
            return false;
        }
        MatchJobPhase phase = existing.get().getPhase();
        if (phase != MatchJobPhase.PENDING && phase != MatchJobPhase.FAILED) {
            return false;
        }
        redisJsonService.setJson(stateKey(type, itemId), MatchJobSnapshot.running(), JOB_TTL);
        return true;
    }

    @Override
    public void saveCompleted(MatchJobItemType type, Long itemId, String matchesJson) {
        redisJsonService.setJson(stateKey(type, itemId), MatchJobSnapshot.completed(matchesJson), JOB_TTL);
    }

    @Override
    public void saveFailed(MatchJobItemType type, Long itemId, String errorMessage) {
        redisJsonService.setJson(stateKey(type, itemId), MatchJobSnapshot.failed(errorMessage), JOB_TTL);
    }

    /** SETNX 락: 이 스레드만 runFoundItemMatch/runLostItemMatch 본문 실행 */
    @Override
    public boolean tryAcquireWorkerLock(MatchJobItemType type, Long itemId) {
        return redisJsonService.setIfAbsent(lockKey(type, itemId), LOCK_VALUE, WORKER_LOCK_TTL);
    }

    @Override
    public void releaseWorkerLock(MatchJobItemType type, Long itemId) {
        redisJsonService.delete(lockKey(type, itemId));
    }

    @Override
    public void delete(MatchJobItemType type, Long itemId) {
        redisJsonService.delete(stateKey(type, itemId));
        redisJsonService.delete(lockKey(type, itemId));
    }

    private String stateKey(MatchJobItemType type, Long itemId) {
        return "finders:match:" + type.name().toLowerCase() + ":" + itemId;
    }

    private String lockKey(MatchJobItemType type, Long itemId) {
        return stateKey(type, itemId) + ":lock";
    }
}
