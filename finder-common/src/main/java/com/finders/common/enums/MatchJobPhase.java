package com.finders.common.enums;

/**
 * Redis에 저장되는 매칭 작업 내부 상태.
 */
public enum MatchJobPhase {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED
}
