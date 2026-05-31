package com.finders.domain.match.service;

/**
 * "매칭 계산을 비동기 스레드에서 실행해 줘" 라고 위임하는 인터페이스.
 *
 * domain 모듈은 @Async를 모르게 하고, finder-app의 AsyncMatchJobExecutor가 구현.
 * (ItemMatchJobService → MatchJobExecutor → AsyncMatchJobExecutor → ItemMatchJobRunner)
 */
public interface MatchJobExecutor {

    /** 습득물 ID 하나에 대한 매칭 계산을 백그라운드에서 시작 */
    void submitFoundItemMatch(Long foundItemId);

    /** 분실물 ID 하나에 대한 매칭 계산을 백그라운드에서 시작 */
    void submitLostItemMatch(Long lostItemId);
}
