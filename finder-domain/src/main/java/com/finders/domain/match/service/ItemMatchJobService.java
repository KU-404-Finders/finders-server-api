package com.finders.domain.match.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.MatchJobPhase;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobSnapshot;
import com.finders.domain.match.store.MatchJobStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

/**
 * 매칭 "작업"의 스케줄·조회를 담당하는 오케스트레이터.
 *
 * [등록 후]
 * scheduleFoundItemMatch → Redis PENDING + MatchJobExecutor.submit(비동기)
 *
 * [GET /matches]
 * getFoundItemMatchesResult → Redis 읽기 → FoundItemMatchesResult(CALCULATING/COMPLETED/FAILED)
 * → Controller가 202/200/503 선택
 *
 * 직접 계산하지 않음. 계산은 ItemMatchJobRunner + ItemMatchCalculator.
 */
@Service
@RequiredArgsConstructor
public class ItemMatchJobService {

    private static final TypeReference<List<LostItemMatchResponse>> FOUND_ITEM_MATCHES_TYPE =
            new TypeReference<>() {};
    private static final TypeReference<List<FoundItemMatchResponse>> LOST_ITEM_MATCHES_TYPE =
            new TypeReference<>() {};

    private final MatchJobStore matchJobStore;
    private final MatchJobExecutor matchJobExecutor;
    private final FoundItemRepository foundItemRepository;
    private final LostItemRepository lostItemRepository;
    private final ObjectMapper objectMapper;

    /**
     * 등록 커밋 후 또는 재시도 시 호출.
     * preparePending 성공 시에만 비동기 워커에 계산을 맡김.
     */
    public void scheduleFoundItemMatch(Long foundItemId) {
        if (matchJobStore.preparePending(MatchJobItemType.FOUND, foundItemId)) {
            matchJobExecutor.submitFoundItemMatch(foundItemId);
        }
    }

    public void scheduleLostItemMatch(Long lostItemId) {
        if (matchJobStore.preparePending(MatchJobItemType.LOST, lostItemId)) {
            matchJobExecutor.submitLostItemMatch(lostItemId);
        }
    }

    /**
     * GET /found-items/{id}/matches 가 호출하는 진입점.
     * DB에 게시글 있는지 확인 후 Redis 스냅샷만 보고 API용 DTO 생성.
     */
    public FoundItemMatchesResult getFoundItemMatchesResult(Long foundItemId) {
        assertFoundItemExists(foundItemId);

        Optional<MatchJobSnapshot> snapshot = matchJobStore.find(MatchJobItemType.FOUND, foundItemId);
        if (snapshot.isEmpty()) {
            // 예: 기능 추가 전에 만든 글, Redis 만료 등 → 지금 스케줄하고 "계산 중" 응답
            scheduleFoundItemMatch(foundItemId);
            return FoundItemMatchesResult.calculating();
        }
        return toFoundItemResult(foundItemId, snapshot.get());
    }

    public LostItemMatchesResult getLostItemMatchesResult(Long lostItemId) {
        assertLostItemExists(lostItemId);

        Optional<MatchJobSnapshot> snapshot = matchJobStore.find(MatchJobItemType.LOST, lostItemId);
        if (snapshot.isEmpty()) {
            scheduleLostItemMatch(lostItemId);
            return LostItemMatchesResult.calculating();
        }
        return toLostItemResult(lostItemId, snapshot.get());
    }

    public void deleteFoundItemMatchJob(Long foundItemId) {
        matchJobStore.delete(MatchJobItemType.FOUND, foundItemId);
    }

    public void deleteLostItemMatchJob(Long lostItemId) {
        matchJobStore.delete(MatchJobItemType.LOST, lostItemId);
    }

    /** Redis 내부 phase → 클라이언트용 MatchResultStatus */
    private FoundItemMatchesResult toFoundItemResult(Long foundItemId, MatchJobSnapshot snapshot) {
        return switch (snapshot.getPhase()) {
            case PENDING, RUNNING -> FoundItemMatchesResult.calculating();
            case COMPLETED -> FoundItemMatchesResult.completed(readFoundItemMatches(snapshot.getMatchesJson()));
            case FAILED -> {
                scheduleFoundItemMatch(foundItemId);
                yield FoundItemMatchesResult.failed();
            }
        };
    }

    private LostItemMatchesResult toLostItemResult(Long lostItemId, MatchJobSnapshot snapshot) {
        return switch (snapshot.getPhase()) {
            case PENDING, RUNNING -> LostItemMatchesResult.calculating();
            case COMPLETED -> LostItemMatchesResult.completed(readLostItemMatches(snapshot.getMatchesJson()));
            case FAILED -> {
                scheduleLostItemMatch(lostItemId);
                yield LostItemMatchesResult.failed();
            }
        };
    }

    private List<LostItemMatchResponse> readFoundItemMatches(String matchesJson) {
        if (matchesJson == null || matchesJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(matchesJson, FOUND_ITEM_MATCHES_TYPE);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장된 습득물 매칭 결과를 읽을 수 없습니다.", e);
        }
    }

    private List<FoundItemMatchResponse> readLostItemMatches(String matchesJson) {
        if (matchesJson == null || matchesJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(matchesJson, LOST_ITEM_MATCHES_TYPE);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장된 분실물 매칭 결과를 읽을 수 없습니다.", e);
        }
    }

    private void assertFoundItemExists(Long foundItemId) {
        if (!foundItemRepository.existsById(foundItemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다.");
        }
    }

    private void assertLostItemExists(Long lostItemId) {
        if (!lostItemRepository.existsById(lostItemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다.");
        }
    }

}
