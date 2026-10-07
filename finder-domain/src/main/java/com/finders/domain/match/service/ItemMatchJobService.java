package com.finders.domain.match.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.embedding.domain.ItemEmbedding;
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
    private final JsonMapper jsonMapper;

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

    /** Feature changes affect the source and every active opposite candidate, including old posts. */
    public void refreshAfterFeaturesChanged(ItemEmbedding.Key key) {
        if (key.type() == ItemEmbedding.ItemType.FOUND) {
            foundItemRepository.findById(key.id())
                    .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                    .ifPresent(item -> scheduleFoundItemMatch(key.id()));
            rescheduleSearchingLostItemMatches();
        } else {
            lostItemRepository.findById(key.id())
                    .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                    .ifPresent(item -> scheduleLostItemMatch(key.id()));
            rescheduleSearchingFoundItemMatches();
        }
    }

    /**
     * Any mutation can affect every active opposite query: ranking considers all active candidates,
     * so limiting invalidation by post age would leave old cached queries stale indefinitely.
     */
    public void rescheduleSearchingFoundItemMatches() {
        foundItemRepository.findSearchingIdsByItemStatus(ItemStatus.SEARCHING)
                .forEach(this::scheduleFoundItemMatch);
    }

    public void rescheduleSearchingLostItemMatches() {
        lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)
                .forEach(item -> scheduleLostItemMatch(item.getId()));
    }

    public FoundItemMatchesResult getFoundItemMatchesResult(Long foundItemId) {
        if (!isFoundItemSearching(foundItemId)) {
            return FoundItemMatchesResult.completed(List.of());
        }

        Optional<MatchJobSnapshot> snapshot = matchJobStore.find(MatchJobItemType.FOUND, foundItemId);
        if (snapshot.isEmpty()) {
            scheduleFoundItemMatch(foundItemId);
            return FoundItemMatchesResult.calculating();
        }
        return toFoundItemResult(foundItemId, snapshot.get());
    }

    public LostItemMatchesResult getLostItemMatchesResult(Long lostItemId) {
        if (!isLostItemSearching(lostItemId)) {
            return LostItemMatchesResult.completed(List.of());
        }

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

    private FoundItemMatchesResult toFoundItemResult(Long foundItemId, MatchJobSnapshot snapshot) {
        return switch (snapshot.getPhase()) {
            case PENDING, RUNNING -> FoundItemMatchesResult.calculating();
            case COMPLETED -> FoundItemMatchesResult.completed(
                    filterActiveLostItemMatches(readFoundItemMatches(snapshot.getMatchesJson())));
            case FAILED -> {
                scheduleFoundItemMatch(foundItemId);
                yield FoundItemMatchesResult.failed();
            }
        };
    }

    private LostItemMatchesResult toLostItemResult(Long lostItemId, MatchJobSnapshot snapshot) {
        return switch (snapshot.getPhase()) {
            case PENDING, RUNNING -> LostItemMatchesResult.calculating();
            case COMPLETED -> LostItemMatchesResult.completed(
                    filterActiveFoundItemMatches(readLostItemMatches(snapshot.getMatchesJson())));
            case FAILED -> {
                scheduleLostItemMatch(lostItemId);
                yield LostItemMatchesResult.failed();
            }
        };
    }

    /** Redis 캐시에 남은 삭제·완료 처리된 후보를 API 응답에서 제외 (재계산 완료 전 방어) */
    private List<LostItemMatchResponse> filterActiveLostItemMatches(List<LostItemMatchResponse> matches) {
        return matches.stream()
                .filter(match -> match.getLostItem() != null && match.getLostItem().getId() != null)
                .filter(match -> lostItemRepository.findById(match.getLostItem().getId())
                        .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                        .isPresent())
                .toList();
    }

    private List<FoundItemMatchResponse> filterActiveFoundItemMatches(List<FoundItemMatchResponse> matches) {
        return matches.stream()
                .filter(match -> match.getFoundItem() != null && match.getFoundItem().getId() != null)
                .filter(match -> foundItemRepository.findById(match.getFoundItem().getId())
                        .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                        .isPresent())
                .toList();
    }

    private List<LostItemMatchResponse> readFoundItemMatches(String matchesJson) {
        if (matchesJson == null || matchesJson.isBlank()) {
            return List.of();
        }
        try {
            return jsonMapper.readValue(matchesJson, FOUND_ITEM_MATCHES_TYPE);
        } catch (JacksonException e) {
            throw new IllegalStateException("저장된 습득물 매칭 결과를 읽을 수 없습니다.", e);
        }
    }

    private List<FoundItemMatchResponse> readLostItemMatches(String matchesJson) {
        if (matchesJson == null || matchesJson.isBlank()) {
            return List.of();
        }
        try {
            return jsonMapper.readValue(matchesJson, LOST_ITEM_MATCHES_TYPE);
        } catch (JacksonException e) {
            throw new IllegalStateException("저장된 분실물 매칭 결과를 읽을 수 없습니다.", e);
        }
    }

    private boolean isFoundItemSearching(Long foundItemId) {
        return foundItemRepository.findById(foundItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."))
                .getItemStatus() == ItemStatus.SEARCHING;
    }

    private boolean isLostItemSearching(Long lostItemId) {
        return lostItemRepository.findById(lostItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."))
                .getItemStatus() == ItemStatus.SEARCHING;
    }

}
