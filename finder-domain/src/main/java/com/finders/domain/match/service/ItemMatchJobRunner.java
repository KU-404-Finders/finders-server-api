package com.finders.domain.match.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ItemMatchJobRunner {

    private final MatchJobStore matchJobStore;
    private final ItemMatchCalculator itemMatchCalculator;
    private final ObjectMapper objectMapper;

    public void runFoundItemMatch(Long foundItemId) {
        if (!matchJobStore.tryAcquireWorkerLock(MatchJobItemType.FOUND, foundItemId)) {
            return;
        }
        try {
            if (!matchJobStore.tryStartRunning(MatchJobItemType.FOUND, foundItemId)) {
                return;
            }
            List<LostItemMatchResponse> matches = itemMatchCalculator.calculateForFoundItem(foundItemId);
            matchJobStore.saveCompleted(
                    MatchJobItemType.FOUND,
                    foundItemId,
                    objectMapper.writeValueAsString(matches)
            );
        } catch (Exception e) {
            log.warn("습득물 매칭 계산 실패 foundItemId={}", foundItemId, e);
            matchJobStore.saveFailed(MatchJobItemType.FOUND, foundItemId, safeErrorMessage(e));
        } finally {
            matchJobStore.releaseWorkerLock(MatchJobItemType.FOUND, foundItemId);
        }
    }

    public void runLostItemMatch(Long lostItemId) {
        if (!matchJobStore.tryAcquireWorkerLock(MatchJobItemType.LOST, lostItemId)) {
            return;
        }
        try {
            if (!matchJobStore.tryStartRunning(MatchJobItemType.LOST, lostItemId)) {
                return;
            }
            List<FoundItemMatchResponse> matches = itemMatchCalculator.calculateForLostItem(lostItemId);
            matchJobStore.saveCompleted(
                    MatchJobItemType.LOST,
                    lostItemId,
                    objectMapper.writeValueAsString(matches)
            );
        } catch (Exception e) {
            log.warn("분실물 매칭 계산 실패 lostItemId={}", lostItemId, e);
            matchJobStore.saveFailed(MatchJobItemType.LOST, lostItemId, safeErrorMessage(e));
        } finally {
            matchJobStore.releaseWorkerLock(MatchJobItemType.LOST, lostItemId);
        }
    }

    private String safeErrorMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message;
    }
}
