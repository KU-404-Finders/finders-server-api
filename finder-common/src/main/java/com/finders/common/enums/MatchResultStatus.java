package com.finders.common.enums;

/**
 * [API 응답 전용] GET /found-items/{id}/matches, GET /lost-items/{id}/matches 의
 * data.status 필드에 실리는 값.
 *
 * HTTP 코드와 함께 씁니다.
 * - CALCULATING → 202 Accepted
 * - COMPLETED   → 200 OK
 * - FAILED      → 503 Service Unavailable
 */
public enum MatchResultStatus {

    /** Redis가 PENDING 또는 RUNNING. 프론트는 잠시 후 같은 API를 다시 호출(폴링). */
    CALCULATING,

    /** Redis가 COMPLETED. data.matches 배열을 화면에 표시하면 됨. */
    COMPLETED,

    /** Redis가 FAILED. 서버가 재시도 스케줄할 수 있음. 잠시 후 GET 재호출. */
    FAILED
}
