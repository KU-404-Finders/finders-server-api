package com.finders.app.match;

import com.finders.domain.match.service.ItemMatchJobRunner;
import com.finders.domain.match.service.MatchJobExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AsyncMatchJobExecutor implements MatchJobExecutor {

    private final ItemMatchJobRunner itemMatchJobRunner;

    @Override
    @Async("matchJobExecutor")
    public void submitFoundItemMatch(Long foundItemId) {
        itemMatchJobRunner.runFoundItemMatch(foundItemId);
    }

    @Override
    @Async("matchJobExecutor")
    public void submitLostItemMatch(Long lostItemId) {
        itemMatchJobRunner.runLostItemMatch(lostItemId);
    }
}
