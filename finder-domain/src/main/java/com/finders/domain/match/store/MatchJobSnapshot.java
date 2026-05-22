package com.finders.domain.match.store;

import com.finders.common.enums.MatchJobPhase;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Redis 한 키(finders:match:found:10 등)에 JSON으로 저장되는 "매칭 작업 메모장" 한 장.
 *
 * Jackson이 이 클래스 ↔ JSON 문자열 로 변환합니다.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MatchJobSnapshot {

    /** 현재 작업 단계 (PENDING → RUNNING → COMPLETED 또는 FAILED) */
    private MatchJobPhase phase;

    /**
     * COMPLETED일 때만 값 있음.
     * List<LostItemMatchResponse> 또는 List<FoundItemMatchResponse> 를
     * ObjectMapper.writeValueAsString 한 문자열.
     */
    private String matchesJson;

    /** FAILED일 때 실패 사유 (로그/디버깅용, API에는 status=FAILED만 주로 사용) */
    private String errorMessage;

    public static MatchJobSnapshot pending() {
        return new MatchJobSnapshot(MatchJobPhase.PENDING, null, null);
    }

    public static MatchJobSnapshot running() {
        return new MatchJobSnapshot(MatchJobPhase.RUNNING, null, null);
    }

    public static MatchJobSnapshot completed(String matchesJson) {
        return new MatchJobSnapshot(MatchJobPhase.COMPLETED, matchesJson, null);
    }

    public static MatchJobSnapshot failed(String errorMessage) {
        return new MatchJobSnapshot(MatchJobPhase.FAILED, null, errorMessage);
    }
}
