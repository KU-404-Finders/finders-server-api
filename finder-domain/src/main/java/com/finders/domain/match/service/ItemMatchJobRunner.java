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

/**
 * 비동기 스레드에서 실제로 돌아가는 "매칭 계산 워커".
 *
 * 호출 경로:
 * ItemMatchJobEventListener → ItemMatchJobService.schedule →
 * AsyncMatchJobExecutor(@Async) → 여기 runFoundItemMatch / runLostItemMatch
 *
 * 한 게시글 ID당:
 * 1) 워커 락 잡기 → 2) RUNNING으로 전이 → 3) ItemMatchCalculator 계산 →
 * 4) Redis에 COMPLETED(또는 FAILED) → 5) 락 풀기
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ItemMatchJobRunner {

    private final MatchJobStore matchJobStore;
    private final ItemMatchCalculator itemMatchCalculator;
    private final ObjectMapper objectMapper;

    public void runFoundItemMatch(Long foundItemId) {
        // 같은 ID에 다른 스레드가 이미 계산 중이면 이 스레드는 아무 것도 안 함
        if (!matchJobStore.tryAcquireWorkerLock(MatchJobItemType.FOUND, foundItemId)) {
            return;
        }
        try {
            // PENDING이 아니면(이미 끝났거나 상태 꼬임) 계산 스킵
            if (!matchJobStore.tryStartRunning(MatchJobItemType.FOUND, foundItemId)) {
                return;
            }
            List<LostItemMatchResponse> matches = itemMatchCalculator.calculateForFoundItem(foundItemId);
            matchJobStore.saveCompleted(
                    MatchJobItemType.FOUND,
                    foundItemId,
                    objectMapper.writeValueAsString(matches) // 자바의 List 객체를 JSON 문자열로 변환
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
