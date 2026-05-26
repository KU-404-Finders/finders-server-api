package com.finders.domain.match.event;

/**
 * 분실물이 매칭 후보 풀에서 빠졌을 때 발행 (삭제, 해결 완료 등).
 * 반대 유형(습득물)의 Redis 매칭 캐시를 갱신하도록 알립니다.
 */
public record LostItemMatchingInvalidatedEvent(Long lostItemId) {
}
