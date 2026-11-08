package com.finders.domain.match.service;

import tools.jackson.databind.json.JsonMapper;
import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ItemMatchJobRunner {

    private final MatchJobStore matchJobStore;
    private final ItemMatchCalculator itemMatchCalculator;
    private final JsonMapper jsonMapper;

    public void runFoundItemMatch(Long foundItemId) {
        run(MatchJobItemType.FOUND, foundItemId,
                () -> jsonMapper.writeValueAsString(itemMatchCalculator.calculateForFoundItem(foundItemId)));
    }

    public void runLostItemMatch(Long lostItemId) {
        run(MatchJobItemType.LOST, lostItemId,
                () -> jsonMapper.writeValueAsString(itemMatchCalculator.calculateForLostItem(lostItemId)));
    }

    private void run(MatchJobItemType type, Long itemId, java.util.function.Supplier<String> calculate) {
        boolean refresh;
        do {
            if (!matchJobStore.tryAcquireWorkerLock(type, itemId)) {
                return;
            }
            try {
                if (matchJobStore.tryStartRunning(type, itemId)) {
                    matchJobStore.saveCompleted(type, itemId, calculate.get());
                }
            } catch (Exception e) {
                log.warn("매칭 계산 실패 type={} itemId={}", type, itemId, e);
                matchJobStore.saveFailed(type, itemId, safeErrorMessage(e));
            } finally {
                // A feature completion during RUNNING must trigger a fresh calculation.
                refresh = matchJobStore.releaseWorkerLockAndPrepareRefresh(type, itemId);
            }
        } while (refresh);
    }

    private String safeErrorMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message;
    }
}
