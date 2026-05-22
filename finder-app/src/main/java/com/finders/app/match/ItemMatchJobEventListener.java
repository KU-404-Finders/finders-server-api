package com.finders.app.match;

import com.finders.domain.match.event.FoundItemRegisteredEvent;
import com.finders.domain.match.event.LostItemRegisteredEvent;
import com.finders.domain.match.service.ItemMatchJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class ItemMatchJobEventListener {

    private final ItemMatchJobService itemMatchJobService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFoundItemRegistered(FoundItemRegisteredEvent event) {
        itemMatchJobService.scheduleFoundItemMatch(event.foundItemId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLostItemRegistered(LostItemRegisteredEvent event) {
        itemMatchJobService.scheduleLostItemMatch(event.lostItemId());
    }
}
