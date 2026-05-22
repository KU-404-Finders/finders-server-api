package com.finders.domain.match.store;

import com.finders.common.enums.MatchJobPhase;
import com.finders.external.redis.service.RedisJsonService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RedisMatchJobStore implements MatchJobStore {

    private static final Duration JOB_TTL = Duration.ofDays(30);
    private static final Duration WORKER_LOCK_TTL = Duration.ofMinutes(5);
    private static final String LOCK_VALUE = "1";

    private final RedisJsonService redisJsonService;

    @Override
    public Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId) {
        return redisJsonService.getJson(stateKey(type, itemId), MatchJobSnapshot.class);
    }

    @Override
    public boolean preparePending(MatchJobItemType type, Long itemId) {
        Optional<MatchJobSnapshot> existing = find(type, itemId);
        if (existing.isPresent() && existing.get().getPhase() == MatchJobPhase.RUNNING) {
            return false;
        }
        redisJsonService.setJson(stateKey(type, itemId), MatchJobSnapshot.pending(), JOB_TTL);
        return true;
    }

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
