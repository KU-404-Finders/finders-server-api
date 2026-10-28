package com.finders.domain.match.service;

import com.finders.common.enums.ItemStatus;
import com.finders.common.enums.MatchWeightsCase;
import com.finders.domain.campus.service.CampusLocationMatchService;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.TextTag;
import com.finders.domain.embedding.service.ItemFeatureQueryService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.matching.MultimodalMatchScorer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ItemMatchCalculatorTest {
    @Mock FoundItemRepository foundItemRepository;
    @Mock LostItemRepository lostItemRepository;
    @Mock CampusLocationMatchService locationMatchService;
    @Mock ItemFeatureQueryService features;
    private ItemMatchCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new ItemMatchCalculator(foundItemRepository, lostItemRepository, locationMatchService,
                features, new MultimodalMatchScorer());
    }

    @Test
    void foundSourceRanksAllCandidatesBeforeTakingTopTenAndKeepsLocationFilter() {
        FoundItem source = mock(FoundItem.class);
        when(source.getId()).thenReturn(100L);
        when(source.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(foundItemRepository.findByIdWithAssociatedBuildings(100L)).thenReturn(Optional.of(source));
        List<LostItem> candidates = new ArrayList<>();
        Map<Long, FeatureSnapshot> candidateFeatures = new HashMap<>();
        for (long id = 1; id <= 12; id++) {
            LostItem item = mock(LostItem.class);
            when(item.getId()).thenReturn(id);
            candidates.add(item);
            candidateFeatures.put(id, text(id >= 11 ? "wallet" : "bag"));
            when(locationMatchService.calculateTotalLocationMatchScore(item, source))
                    .thenReturn(id == 12 ? 0.0 : id == 11 ? 0.8 : 1.0);
        }
        when(lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)).thenReturn(candidates);
        when(features.loadFeatures(ItemType.FOUND, List.of(100L))).thenReturn(Map.of(100L, text("wallet")));
        when(features.loadFeatures(eq(ItemType.LOST), any())).thenReturn(candidateFeatures);

        var matches = calculator.calculateForFoundItem(100L);

        assertThat(matches).hasSize(10);
        assertThat(matches.getFirst().getLostItem().getId()).isEqualTo(11L);
        assertThat(matches.getFirst().getLocationScore()).isEqualTo(0.8);
        // location 0.8 × 0.40 + text (object match 1.0 × confidence 0.5) × 0.30 = 0.47; no category on mocks
        assertThat(matches.getFirst().getTotalScore()).isCloseTo(0.47, org.assertj.core.api.Assertions.within(1e-12));
        assertThat(matches.getFirst().getWeightsCase()).isEqualTo(MatchWeightsCase.LOCATION_TEXT);
        assertThat(matches).noneMatch(match -> match.getLostItem().getId() == 12L);
        verify(features).loadFeatures(ItemType.LOST, candidates.stream().map(LostItem::getId).toList());
        verify(features, times(2)).loadFeatures(any(), any());
    }

    @Test
    void lostSourceAlsoRanksAllCandidatesBeforeTopTen() {
        LostItem source = mock(LostItem.class);
        when(source.getId()).thenReturn(100L);
        when(source.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(lostItemRepository.findById(100L)).thenReturn(Optional.of(source));
        List<FoundItem> candidates = new ArrayList<>();
        Map<Long, FeatureSnapshot> candidateFeatures = new HashMap<>();
        for (long id = 1; id <= 11; id++) {
            FoundItem item = mock(FoundItem.class);
            when(item.getId()).thenReturn(id);
            candidates.add(item);
            candidateFeatures.put(id, text(id == 11 ? "wallet" : "bag"));
            when(locationMatchService.calculateTotalLocationMatchScore(source, item)).thenReturn(id == 11 ? 0.8 : 1.0);
        }
        when(foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)).thenReturn(candidates);
        when(features.loadFeatures(ItemType.LOST, List.of(100L))).thenReturn(Map.of(100L, text("wallet")));
        when(features.loadFeatures(eq(ItemType.FOUND), any())).thenReturn(candidateFeatures);

        var matches = calculator.calculateForLostItem(100L);

        assertThat(matches).hasSize(10);
        assertThat(matches.getFirst().getFoundItem().getId()).isEqualTo(11L);
        verify(features).loadFeatures(ItemType.FOUND, candidates.stream().map(FoundItem::getId).toList());
        verify(features, times(2)).loadFeatures(any(), any());
    }

    @Test
    void absentFeaturesKeepLocationScoresAndNewestFirstTieBreak() {
        LostItem source = mock(LostItem.class);
        when(source.getId()).thenReturn(100L);
        when(source.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(lostItemRepository.findById(100L)).thenReturn(Optional.of(source));
        FoundItem older = mock(FoundItem.class);
        FoundItem newer = mock(FoundItem.class);
        when(older.getId()).thenReturn(1L);
        when(newer.getId()).thenReturn(2L);
        when(older.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 1, 1, 0, 0));
        when(newer.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 2, 1, 0, 0));
        when(foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)).thenReturn(List.of(older, newer));
        when(locationMatchService.calculateTotalLocationMatchScore(eq(source), any())).thenReturn(0.7);
        when(features.loadFeatures(any(), any())).thenReturn(Map.of());

        var matches = calculator.calculateForLostItem(100L);

        assertThat(matches).extracting(match -> match.getFoundItem().getId()).containsExactly(2L, 1L);
        assertThat(matches).allSatisfy(match -> {
            assertThat(match.getTotalScore()).isCloseTo(0.28, org.assertj.core.api.Assertions.within(1e-12)); // 0.7 × 0.40, no text/image
            assertThat(match.getTextScore()).isNull();
            assertThat(match.getImageScore()).isNull();
            assertThat(match.getWeightsCase()).isEqualTo(MatchWeightsCase.LOCATION_ONLY);
        });
    }

    @Test
    void inactiveSourceSkipsFeaturesAndCandidateScan() {
        LostItem source = mock(LostItem.class);
        when(source.getItemStatus()).thenReturn(ItemStatus.RETURNED);
        when(lostItemRepository.findById(100L)).thenReturn(Optional.of(source));
        assertThat(calculator.calculateForLostItem(100L)).isEmpty();
        verifyNoInteractions(features, foundItemRepository, locationMatchService);
    }

    private static FeatureSnapshot text(String object) {
        return new FeatureSnapshot(Set.of(new TextTag("object", object)), null, true, false, 1,
                new TextPipeline("gemini", "rev", "schema", "normal", "input"), null);
    }
}
