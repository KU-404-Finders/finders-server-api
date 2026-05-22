package com.finders.domain.match.event;

/**
 * 분실물 등록이 DB 커밋된 뒤 매칭 비동기 작업을 트리거하기 위한 이벤트.
 * LostItemService.create() → publishEvent → ItemMatchJobEventListener.
 */
public record LostItemRegisteredEvent(Long lostItemId) {
}
