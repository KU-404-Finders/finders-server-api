package com.finders.domain.match.store;

import java.util.Optional;

public interface MatchJobStore {

    Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId);

    /**
     * 새 작업을 PENDING으로 등록.
     * @return true면 PENDING 저장 성공 → 비동기 submit 해도 됨.
     *         false면 이미 RUNNING → 완료 후 재계산 표시를 남기고 submit 생략.
     */
    boolean preparePending(MatchJobItemType type, Long itemId);

    /** PENDING 또는 FAILED에서 RUNNING으로 전이할 때만 true를 반환한다. */
    boolean tryStartRunning(MatchJobItemType type, Long itemId);

    void saveCompleted(MatchJobItemType type, Long itemId, String matchesJson);

    void saveFailed(MatchJobItemType type, Long itemId, String errorMessage);

    /** 같은 게시글의 중복 계산을 막는 워커 락을 획득한다. */
    boolean tryAcquireWorkerLock(MatchJobItemType type, Long itemId);

    void releaseWorkerLock(MatchJobItemType type, Long itemId);

    /** Atomically releases the worker and schedules a refresh requested during its calculation. */
    boolean releaseWorkerLockAndPrepareRefresh(MatchJobItemType type, Long itemId);

    /** 게시글 RETURNED 등으로 매칭 결과가 더 이상 필요 없을 때 키 삭제 */
    void delete(MatchJobItemType type, Long itemId);
}
