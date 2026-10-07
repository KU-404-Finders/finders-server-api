package com.finders.domain.match.store;

import com.finders.external.redis.service.RedisJsonService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class RedisMatchJobStore implements MatchJobStore {

    private static final Duration JOB_TTL = Duration.ofDays(30);
    /** 워커가 죽어도 락이 영원히 남지 않게 하는 TTL */
    private static final Duration WORKER_LOCK_TTL = Duration.ofMinutes(5);
    private final ThreadLocal<Map<String, String>> workerTokens = ThreadLocal.withInitial(HashMap::new);

    private final RedisJsonService redisJsonService;
    private final JsonMapper jsonMapper;
    private final MatchCacheVersion cacheVersion;

    private static final String PREPARE_PENDING = """
            if redis.call('EXISTS', KEYS[2]) == 1 then
                redis.call('SET', KEYS[3], '1', 'PX', ARGV[2])
                return 0
            end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1
            """;
    private static final String START_RUNNING = """
            if redis.call('GET', KEYS[2]) ~= ARGV[3] then return 0 end
            local raw = redis.call('GET', KEYS[1])
            if not raw then return 0 end
            local phase = cjson.decode(raw).phase
            if phase ~= 'PENDING' and phase ~= 'FAILED' then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1
            """;
    private static final String FINISH_RUNNING = """
            if redis.call('GET', KEYS[3]) ~= ARGV[4] then return 0 end
            local raw = redis.call('GET', KEYS[1])
            if not raw or cjson.decode(raw).phase ~= 'RUNNING' then return 0 end
            local result = ARGV[1]
            if redis.call('EXISTS', KEYS[2]) == 1 then result = ARGV[3] end
            redis.call('SET', KEYS[1], result, 'PX', ARGV[2])
            return 1
            """;
    private static final String RELEASE_AND_REFRESH = """
            local owner = redis.call('GET', KEYS[2])
            if owner and owner ~= ARGV[3] then return 0 end
            if owner then redis.call('DEL', KEYS[2]) end
            if redis.call('DEL', KEYS[3]) == 0 then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1
            """;
    private static final String RELEASE_LOCK = """
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            redis.call('DEL', KEYS[1])
            return 1
            """;
    private static final String DELETE_JOB = """
            redis.call('DEL', KEYS[1], KEYS[2])
            return 1
            """;

    @Override
    public Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId) {
        return redisJsonService.getJson(stateKey(type, itemId), MatchJobSnapshot.class);
    }

    @Override
    public boolean preparePending(MatchJobItemType type, Long itemId) {
        return redisJsonService.executeAtomic(PREPARE_PENDING,
                List.of(stateKey(type, itemId), lockKey(type, itemId), refreshKey(type, itemId)),
                jsonMapper.writeValueAsString(MatchJobSnapshot.pending()), ttlMillis()) == 1;
    }

    @Override
    public boolean tryStartRunning(MatchJobItemType type, Long itemId) {
        return redisJsonService.executeAtomic(START_RUNNING, List.of(stateKey(type, itemId), lockKey(type, itemId)),
                jsonMapper.writeValueAsString(MatchJobSnapshot.running()), ttlMillis(), workerToken(type, itemId)) == 1;
    }

    @Override
    public void saveCompleted(MatchJobItemType type, Long itemId, String matchesJson) {
        finishRunning(type, itemId, MatchJobSnapshot.completed(matchesJson));
    }

    @Override
    public void saveFailed(MatchJobItemType type, Long itemId, String errorMessage) {
        finishRunning(type, itemId, MatchJobSnapshot.failed(errorMessage));
    }

    @Override
    public boolean tryAcquireWorkerLock(MatchJobItemType type, Long itemId) {
        String token = UUID.randomUUID().toString();
        boolean acquired = redisJsonService.setIfAbsent(lockKey(type, itemId), token, WORKER_LOCK_TTL);
        if (acquired) {
            workerTokens.get().put(lockKey(type, itemId), token);
        }
        return acquired;
    }

    @Override
    public void releaseWorkerLock(MatchJobItemType type, Long itemId) {
        try {
            redisJsonService.executeAtomic(RELEASE_LOCK, List.of(lockKey(type, itemId)), workerToken(type, itemId));
        } finally {
            forgetWorkerToken(type, itemId);
        }
    }

    @Override
    public void delete(MatchJobItemType type, Long itemId) {
        // Keep an active worker's lock: its guarded completion must not overwrite a newer job.
        redisJsonService.executeAtomic(DELETE_JOB,
                List.of(stateKey(type, itemId), refreshKey(type, itemId)));
    }

    @Override
    public boolean releaseWorkerLockAndPrepareRefresh(MatchJobItemType type, Long itemId) {
        try {
            return redisJsonService.executeAtomic(RELEASE_AND_REFRESH,
                    List.of(stateKey(type, itemId), lockKey(type, itemId), refreshKey(type, itemId)),
                    jsonMapper.writeValueAsString(MatchJobSnapshot.pending()), ttlMillis(), workerToken(type, itemId)) == 1;
        } finally {
            forgetWorkerToken(type, itemId);
        }
    }

    private void finishRunning(MatchJobItemType type, Long itemId, MatchJobSnapshot result) {
        redisJsonService.executeAtomic(FINISH_RUNNING,
                List.of(stateKey(type, itemId), refreshKey(type, itemId), lockKey(type, itemId)),
                jsonMapper.writeValueAsString(result), ttlMillis(),
                jsonMapper.writeValueAsString(MatchJobSnapshot.pending()), workerToken(type, itemId));
    }

    private String workerToken(MatchJobItemType type, Long itemId) {
        return workerTokens.get().getOrDefault(lockKey(type, itemId), "");
    }

    private void forgetWorkerToken(MatchJobItemType type, Long itemId) {
        Map<String, String> tokens = workerTokens.get();
        tokens.remove(lockKey(type, itemId));
        if (tokens.isEmpty()) workerTokens.remove();
    }

    private String refreshKey(MatchJobItemType type, Long itemId) {
        return stateKey(type, itemId) + ":refresh";
    }

    private String ttlMillis() {
        return Long.toString(JOB_TTL.toMillis());
    }

    private String stateKey(MatchJobItemType type, Long itemId) {
        return "finders:match:" + cacheVersion.namespace() + ":" + type.name().toLowerCase() + ":" + itemId;
    }

    private String lockKey(MatchJobItemType type, Long itemId) {
        return stateKey(type, itemId) + ":lock";
    }
}
