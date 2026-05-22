package com.finders.domain.match.service;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.service.CampusLocationMatchService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ItemMatchCalculator {

    static final int DEFAULT_MATCH_LIMIT = 5;

    private final FoundItemRepository foundItemRepository;
    private final LostItemRepository lostItemRepository;
    private final CampusLocationMatchService locationMatchService;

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
        List<LostItem> candidates = lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING);
        return locationMatchService.rankLostItemsByLocationScore(foundItem, candidates, limit).stream()
                .map(lostItem -> LostItemMatchResponse.builder()
                        .locationScore(locationMatchService.calculateTotalLocationMatchScore(lostItem, foundItem))
                        .lostItem(toLostItemSummary(lostItem))
                        .build())
                .toList();
    }

    private List<FoundItemMatchResponse> rankFoundItems(LostItem lostItem, int limit) {
        List<FoundItem> candidates = foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING);
        return locationMatchService.rankFoundItemsByLocationScore(lostItem, candidates, limit).stream()
                .map(foundItem -> FoundItemMatchResponse.builder()
                        .locationScore(locationMatchService.calculateTotalLocationMatchScore(lostItem, foundItem))
                        .foundItem(toFoundItemSummary(foundItem))
                        .build())
                .toList();
    }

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
