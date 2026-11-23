package com.finders.domain.match.service;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.service.CampusLocationMatchService;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.ItemEmbedding.Key;
import com.finders.domain.embedding.service.ItemFeatureQueryService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.matching.MultimodalMatchScore;
import com.finders.domain.matching.MultimodalMatchScorer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;
import java.time.LocalDateTime;

/** 비동기 워커에서만 후보를 계산한다. 조회 요청은 Redis 결과를 읽는다. */
@Service
@RequiredArgsConstructor
public class ItemMatchCalculator {

    static final int DEFAULT_MATCH_LIMIT = 10;

    private final FoundItemRepository foundItemRepository;
    private final LostItemRepository lostItemRepository;
    private final CampusLocationMatchService locationMatchService;
    private final ItemFeatureQueryService featureQueryService;
    private final MultimodalMatchScorer multimodalMatchScorer;

    @Transactional(readOnly = true)
    public List<LostItemMatchResponse> calculateForFoundItem(Long foundItemId) {
        FoundItem foundItem = foundItemRepository.findByIdWithAssociatedBuildings(foundItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));
        if (foundItem.getItemStatus() != ItemStatus.SEARCHING) {
            return List.of();
        }
        return rankLostItems(foundItem, DEFAULT_MATCH_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<FoundItemMatchResponse> calculateForLostItem(Long lostItemId) {
        LostItem lostItem = lostItemRepository.findById(lostItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));
        if (lostItem.getItemStatus() != ItemStatus.SEARCHING) {
            return List.of();
        }
        return rankFoundItems(lostItem, DEFAULT_MATCH_LIMIT);
    }

    private List<LostItemMatchResponse> rankLostItems(FoundItem foundItem, int limit) {
        return scoreLostItems(foundItem)
                .sorted(scoreOrder(candidate -> candidate.item().getCreatedAt()))
                .limit(limit)
                .map(candidate -> LostItemMatchResponse.builder()
                        .locationScore(candidate.score().locationScore())
                        .textScore(candidate.score().textScore())
                        .imageScore(candidate.score().imageScore())
                        .rawImageCosine(candidate.score().rawImageCosine())
                        .totalScore(candidate.score().totalScore())
                        .weightsCase(candidate.score().weightsCase())
                        .lostItem(toLostItemSummary(candidate.item()))
                        .build())
                .toList();
    }

    private Stream<ScoredCandidate<LostItem>> scoreLostItems(FoundItem foundItem) {
        List<LostItem> candidates = lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING);
        FeatureSnapshot source = featureQueryService.loadFeatures(ItemType.FOUND, List.of(foundItem.getId()))
                .get(foundItem.getId());
        Map<Long, FeatureSnapshot> features = featureQueryService.loadFeatures(
                ItemType.LOST, candidates.stream().map(LostItem::getId).toList());
        return candidates.stream()
                .map(candidate -> new ScoredCandidate<>(candidate, multimodalMatchScorer.score(
                        locationMatchService.calculateTotalLocationMatchScore(candidate, foundItem),
                        source, features.get(candidate.getId()), foundItem.getKind(), candidate.getKind())))
                .filter(candidate -> candidate.score().locationScore() > 0.0);
    }

    private List<FoundItemMatchResponse> rankFoundItems(LostItem lostItem, int limit) {
        return scoreFoundItems(lostItem)
                .sorted(scoreOrder(candidate -> candidate.item().getCreatedAt()))
                .limit(limit)
                .map(candidate -> FoundItemMatchResponse.builder()
                        .locationScore(candidate.score().locationScore())
                        .textScore(candidate.score().textScore())
                        .imageScore(candidate.score().imageScore())
                        .rawImageCosine(candidate.score().rawImageCosine())
                        .totalScore(candidate.score().totalScore())
                        .weightsCase(candidate.score().weightsCase())
                        .foundItem(toFoundItemSummary(candidate.item()))
                        .build())
                .toList();
    }

    private Stream<ScoredCandidate<FoundItem>> scoreFoundItems(LostItem lostItem) {
        List<FoundItem> candidates = foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING);
        FeatureSnapshot source = featureQueryService.loadFeatures(ItemType.LOST, List.of(lostItem.getId()))
                .get(lostItem.getId());
        Map<Long, FeatureSnapshot> features = featureQueryService.loadFeatures(
                ItemType.FOUND, candidates.stream().map(FoundItem::getId).toList());
        return candidates.stream()
                .map(candidate -> new ScoredCandidate<>(candidate, multimodalMatchScorer.score(
                        locationMatchService.calculateTotalLocationMatchScore(lostItem, candidate),
                        source, features.get(candidate.getId()), lostItem.getKind(), candidate.getKind())))
                .filter(candidate -> candidate.score().locationScore() > 0.0);
    }

    public record NotificationCandidate(long postId, double totalScore) {}

    @Transactional(readOnly = true)
    public List<NotificationCandidate> calculateNotificationCandidates(Key source) {
        return switch (source.type()) {
            case FOUND -> foundItemRepository.findByIdWithAssociatedBuildings(source.id())
                    .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                    .stream().flatMap(this::scoreLostItems)
                    .map(candidate -> new NotificationCandidate(candidate.item().getId(), candidate.score().totalScore()))
                    .toList();
            case LOST -> lostItemRepository.findById(source.id())
                    .filter(item -> item.getItemStatus() == ItemStatus.SEARCHING)
                    .stream().flatMap(this::scoreFoundItems)
                    .map(candidate -> new NotificationCandidate(candidate.item().getId(), candidate.score().totalScore()))
                    .toList();
        };
    }

    private static <T> Comparator<ScoredCandidate<T>> scoreOrder(
            java.util.function.Function<ScoredCandidate<T>, LocalDateTime> createdAt) {
        return Comparator.<ScoredCandidate<T>>comparingDouble(candidate -> candidate.score().totalScore())
                .reversed()
                .thenComparing(createdAt, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private record ScoredCandidate<T>(T item, MultimodalMatchScore score) { }

    private LostItemSummaryResponse toLostItemSummary(LostItem lostItem) {
        return LostItemSummaryResponse.builder()
                .id(lostItem.getId())
                .title(lostItem.getTitle())
                .kind(lostItem.getKind())
                .imageUrl(lostItem.getImageUrl())
                .itemStatus(lostItem.getItemStatus())
                .createdAt(lostItem.getCreatedAt())
                .build();
    }

    private FoundItemSummaryResponse toFoundItemSummary(FoundItem foundItem) {
        return FoundItemSummaryResponse.builder()
                .id(foundItem.getId())
                .title(foundItem.getTitle())
                .kind(foundItem.getKind())
                .imageUrl(foundItem.getImageUrl())
                .itemStatus(foundItem.getItemStatus())
                .locationType(foundItem.getLocationType())
                .associatedBuildingNames(foundItem.getAssociatedBuildingNames())
                .createdAt(foundItem.getCreatedAt())
                .build();
    }
}
