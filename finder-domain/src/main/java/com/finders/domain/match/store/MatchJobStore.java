package com.finders.domain.match.store;

import java.util.Optional;

public interface MatchJobStore {

    Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId);

    /**
     * RUNNING 중이 아니면 PENDING으로 초기화합니다. RUNNING이면 false.
     */
    boolean preparePending(MatchJobItemType type, Long itemId);

    /**
     * PENDING 또는 FAILED 상태일 때만 RUNNING으로 전환합니다.
     */
    boolean tryStartRunning(MatchJobItemType type, Long itemId);

    void saveCompleted(MatchJobItemType type, Long itemId, String matchesJson);

    void saveFailed(MatchJobItemType type, Long itemId, String errorMessage);

    boolean tryAcquireWorkerLock(MatchJobItemType type, Long itemId);

    void releaseWorkerLock(MatchJobItemType type, Long itemId);

    void delete(MatchJobItemType type, Long itemId);
}
