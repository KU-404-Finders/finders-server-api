package com.finders.app.match;

import com.finders.domain.match.event.FoundItemMatchingInvalidatedEvent;
import com.finders.domain.match.event.FoundItemRegisteredEvent;
import com.finders.domain.match.event.LostItemMatchingInvalidatedEvent;
import com.finders.domain.match.event.LostItemRegisteredEvent;
import com.finders.domain.match.service.ItemMatchJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * FoundItemService / LostItemService 가 publish 한 "등록됨" 이벤트를 받는 리스너.
 *
 * @TransactionalEventListener(AFTER_COMMIT):
 *   DB 트랜잭션이 성공적으로 commit 된 뒤에만 실행.
 *   → 등록이 롤백되면 매칭도 시작 안 함.
 *   → HTTP 응답은 보통 이미 나간 뒤일 수 있음 (비동기 매칭의 핵심).
 */
@Component
@RequiredArgsConstructor
public class ItemMatchJobEventListener {

    private final ItemMatchJobService itemMatchJobService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFoundItemRegistered(FoundItemRegisteredEvent event) {
        itemMatchJobService.scheduleFoundItemMatch(event.foundItemId());
        // 최근 30일·SEARCHING 분실물만 매칭 캐시 갱신
        itemMatchJobService.rescheduleSearchingLostItemMatches();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLostItemRegistered(LostItemRegisteredEvent event) {
        itemMatchJobService.scheduleLostItemMatch(event.lostItemId());
        // 최근 30일·SEARCHING 습득물만 매칭 캐시 갱신
        itemMatchJobService.rescheduleSearchingFoundItemMatches();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFoundItemMatchingInvalidated(FoundItemMatchingInvalidatedEvent event) {
        itemMatchJobService.rescheduleSearchingLostItemMatches();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLostItemMatchingInvalidated(LostItemMatchingInvalidatedEvent event) {
        itemMatchJobService.rescheduleSearchingFoundItemMatches();
    }
}
