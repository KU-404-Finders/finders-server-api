package com.finders.common.enums;

/**
 * [Redis 전용] 매칭 "작업"이 지금 어디까지 진행됐는지 서버 내부에서 기록하는 상태.
 *
 * 클라이언트가 보는 CALCULATING/COMPLETED/FAILED(MatchResultStatus)와는 별개입니다.
 * ItemMatchJobService가 Redis 스냅샷을 읽고 API용 status로 바꿔서 내려줍니다.
 */
public enum MatchJobPhase {

    /** 작업이 예약됨. 아직 계산 스레드가 RUNNING으로 바꾸기 전, 또는 곧 시작할 예정. */
    PENDING,

    /** 지금 ItemMatchJobRunner가 위치 매칭 계산을 실행 중. */
    RUNNING,

    /** 계산 끝. matchesJson 필드에 후보 목록(JSON 문자열)이 저장됨. */
    COMPLETED,

    /** 계산 중 예외 등으로 실패. errorMessage에 원인 저장. */
    FAILED
}
