package com.finders.domain.match.event;

import com.finders.domain.embedding.domain.ItemFeaturesChangedEvent;
import com.finders.domain.match.service.ItemMatchJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ItemFeaturesMatchRefreshListener {
    private final ItemMatchJobService itemMatchJobService;

    // The feature worker publishes only after its guarded write has committed.
    @EventListener
    public void onFeaturesChanged(ItemFeaturesChangedEvent event) {
        itemMatchJobService.refreshAfterFeaturesChanged(event.key());
    }
}
