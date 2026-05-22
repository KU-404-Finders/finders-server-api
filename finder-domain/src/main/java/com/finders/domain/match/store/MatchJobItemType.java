package com.finders.domain.match.store;

/**
 * Redis 키를 나누기 위한 구분자.
 *
 * FOUND → finders:match:found:{게시글id}
 * LOST  → finders:match:lost:{게시글id}
 */
public enum MatchJobItemType {
    FOUND,
    LOST
}
