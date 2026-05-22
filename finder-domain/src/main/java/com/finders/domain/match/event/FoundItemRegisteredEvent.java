package com.finders.domain.match.event;

/**
 * 습득물이 DB에 저장된 뒤 "매칭 작업을 시작해라"고 알리는 Spring 이벤트.
 *
 * FoundItemService.create() 마지막에서 publishEvent()로 발행.
 * ItemMatchJobEventListener가 AFTER_COMMIT 에서 받아 scheduleFoundItemMatch() 호출.
 *
 * record = 불변 데이터 꾸러미. 여기서는 foundItemId 하나만 필요.
 */
public record FoundItemRegisteredEvent(Long foundItemId) {
}
