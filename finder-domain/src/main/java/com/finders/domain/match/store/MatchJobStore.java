package com.finders.domain.match.store;

import java.util.Optional;

/**
 * 매칭 작업 상태를 저장/조회하는 저장소 인터페이스.
 *
 * 구현체: RedisMatchJobStore (Redis)
 * domain은 인터페이스만 알고, Redis 구현은 같은 모듈의 RedisMatchJobStore.
 */
public interface MatchJobStore {

    /** Redis에 저장된 스냅샷 조회. 없으면 Optional.empty() → "아직 한 번도 스케줄 안 됨" */
    Optional<MatchJobSnapshot> find(MatchJobItemType type, Long itemId);

    /**
     * 새 작업을 PENDING으로 등록.
     * @return true면 PENDING 저장 성공 → 비동기 submit 해도 됨.
     *         false면 이미 RUNNING → 같은 ID에 작업이 돌고 있으니 submit 생략.
     */
    boolean preparePending(MatchJobItemType type, Long itemId);

    /**
     * PENDING(또는 FAILED) → RUNNING 으로 바꿀 수 있을 때만 true.
     * 워커가 "이제 계산 시작"할 때 한 번 호출.
     */
    boolean tryStartRunning(MatchJobItemType type, Long itemId);

    /** 계산 성공 후 COMPLETED + matches JSON 저장 */
    void saveCompleted(MatchJobItemType type, Long itemId, String matchesJson);

    /** 계산 실패 시 FAILED 저장 */
    void saveFailed(MatchJobItemType type, Long itemId, String errorMessage);

    /**
     * 워커 락 획득 (Redis SETNX).
     * 같은 게시글 ID에 대해 동시에 두 스레드가 계산하지 않게 함.
     */
    boolean tryAcquireWorkerLock(MatchJobItemType type, Long itemId);

    /** 워커 락 해제 (계산 끝나면 finally에서 호출) */
    void releaseWorkerLock(MatchJobItemType type, Long itemId);

    /** 게시글 RETURNED 등으로 매칭 결과가 더 이상 필요 없을 때 키 삭제 */
    void delete(MatchJobItemType type, Long itemId);
}
