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

/** 게시글 트랜잭션이 커밋된 뒤에만 비동기 매칭을 예약한다. */
@Component
@RequiredArgsConstructor
public class ItemMatchJobEventListener {

    private final ItemMatchJobService itemMatchJobService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFoundItemRegistered(FoundItemRegisteredEvent event) {
        itemMatchJobService.scheduleFoundItemMatch(event.foundItemId());
        itemMatchJobService.rescheduleSearchingLostItemMatches();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLostItemRegistered(LostItemRegisteredEvent event) {
        itemMatchJobService.scheduleLostItemMatch(event.lostItemId());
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
