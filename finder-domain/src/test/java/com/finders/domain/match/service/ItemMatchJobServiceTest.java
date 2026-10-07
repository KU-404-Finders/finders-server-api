package com.finders.domain.match.service;

import tools.jackson.databind.json.JsonMapper;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.common.enums.MatchResultStatus;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobSnapshot;
import com.finders.domain.match.store.MatchJobStore;
import com.finders.domain.embedding.domain.ItemEmbedding;
import com.finders.common.enums.MatchWeightsCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.lostitem.domain.LostItem;

@ExtendWith(MockitoExtension.class)
class ItemMatchJobServiceTest {

    @Mock
    private MatchJobStore matchJobStore;

    @Mock
    private MatchJobExecutor matchJobExecutor;

    @Mock
    private FoundItemRepository foundItemRepository;

    @Mock
    private LostItemRepository lostItemRepository;

    @Spy
    private JsonMapper jsonMapper = JsonMapper.builder().build();

    @InjectMocks
    private ItemMatchJobService itemMatchJobService;

    @Test
    void scheduleFoundItemMatch_submitsOnlyWhenPendingPrepared() {
        when(matchJobStore.preparePending(MatchJobItemType.FOUND, 1L)).thenReturn(true);

        itemMatchJobService.scheduleFoundItemMatch(1L);

        verify(matchJobExecutor).submitFoundItemMatch(1L);
    }

    @Test
    void scheduleFoundItemMatch_skipsWhenAlreadyRunning() {
        when(matchJobStore.preparePending(MatchJobItemType.FOUND, 1L)).thenReturn(false);

        itemMatchJobService.scheduleFoundItemMatch(1L);

        verify(matchJobExecutor, never()).submitFoundItemMatch(any());
    }

    @Test
    void getFoundItemMatchesResult_returnsCalculatingWhenPending() {
        activeFoundItem(1L);
        when(matchJobStore.find(MatchJobItemType.FOUND, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.pending()));

        FoundItemMatchesResult result = itemMatchJobService.getFoundItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.CALCULATING);
    }

    @Test
    void getFoundItemMatchesResult_returnsCompletedMatches() {
        String json = jsonMapper.writeValueAsString(List.of());

        activeFoundItem(1L);
        when(matchJobStore.find(MatchJobItemType.FOUND, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.completed(json)));

        FoundItemMatchesResult result = itemMatchJobService.getFoundItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).isEmpty();
    }

    @Test
    void getLostItemMatchesResult_schedulesWhenSnapshotMissing() {
        activeLostItem(2L);
        when(matchJobStore.find(MatchJobItemType.LOST, 2L)).thenReturn(Optional.empty());
        when(matchJobStore.preparePending(MatchJobItemType.LOST, 2L)).thenReturn(true);

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(2L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.CALCULATING);
        verify(matchJobExecutor).submitLostItemMatch(2L);
    }

    @Test
    void getLostItemMatchesResult_excludesDeletedOrCompletedFoundItemsFromCache() {
        FoundItemMatchResponse match = FoundItemMatchResponse.builder()
                .locationScore(1.0)
                .foundItem(FoundItemSummaryResponse.builder()
                        .id(99L)
                        .title("삭제된 습득물")
                        .kind("지갑")
                        .imageUrl("http://localhost/uploads/x.jpg")
                        .itemStatus(ItemStatus.SEARCHING)
                        .locationType(FoundLocationType.INDOOR)
                        .associatedBuildingNames(List.of("행정관"))
                        .createdAt(LocalDateTime.parse("2026-05-26T09:38:52.801718"))
                        .build())
                .build();
        String json = jsonMapper.writeValueAsString(List.of(match));

        activeLostItem(1L);
        when(foundItemRepository.findById(99L)).thenReturn(Optional.empty());
        when(matchJobStore.find(MatchJobItemType.LOST, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.completed(json)));

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).isEmpty();
    }

    @Test
    void getLostItemMatchesResult_returnsCompletedWithNonEmptyMatches() {
        FoundItemMatchResponse match = FoundItemMatchResponse.builder()
                .locationScore(1.0)
                .foundItem(FoundItemSummaryResponse.builder()
                        .id(1L)
                        .title("검은 지갑 습득")
                        .kind("지갑")
                        .imageUrl("http://localhost/uploads/x.jpg")
                        .itemStatus(ItemStatus.SEARCHING)
                        .locationType(FoundLocationType.INDOOR)
                        .associatedBuildingNames(List.of("행정관"))
                        .createdAt(LocalDateTime.parse("2026-05-26T09:38:52.801718"))
                        .build())
                .build();
        String json = jsonMapper.writeValueAsString(List.of(match));

        FoundItem activeFoundItem = mock(FoundItem.class);
        when(activeFoundItem.getItemStatus()).thenReturn(ItemStatus.SEARCHING);

        activeLostItem(1L);
        when(foundItemRepository.findById(1L)).thenReturn(Optional.of(activeFoundItem));
        when(matchJobStore.find(MatchJobItemType.LOST, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.completed(json)));

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).hasSize(1);
        assertThat(result.getMatches().getFirst().getLocationScore()).isEqualTo(1.0);
    }

    @Test
    void rescheduleSearchingFoundItemMatches_includesAllAges() {
        FoundItem olderThanThirtyDays = FoundItem.builder().itemStatus(ItemStatus.SEARCHING).build();
        org.springframework.test.util.ReflectionTestUtils.setField(olderThanThirtyDays, "id", 10L);
        org.springframework.test.util.ReflectionTestUtils.setField(olderThanThirtyDays, "createdAt", LocalDateTime.now().minusDays(365));
        when(foundItemRepository.findSearchingIdsByItemStatus(ItemStatus.SEARCHING))
                .thenReturn(List.of(olderThanThirtyDays.getId(), 11L));
        when(matchJobStore.preparePending(eq(MatchJobItemType.FOUND), any())).thenReturn(true);

        itemMatchJobService.rescheduleSearchingFoundItemMatches();

        verify(matchJobExecutor).submitFoundItemMatch(10L);
        verify(matchJobExecutor).submitFoundItemMatch(11L);
        verify(foundItemRepository, never()).findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void rescheduleSearchingLostItemMatches_includesAllAges() {
        LostItem olderThanThirtyDays = LostItem.builder().itemStatus(ItemStatus.SEARCHING).build();
        org.springframework.test.util.ReflectionTestUtils.setField(olderThanThirtyDays, "id", 20L);
        org.springframework.test.util.ReflectionTestUtils.setField(olderThanThirtyDays, "createdAt", LocalDateTime.now().minusDays(365));
        when(lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING))
                .thenReturn(List.of(olderThanThirtyDays));
        when(matchJobStore.preparePending(MatchJobItemType.LOST, 20L)).thenReturn(true);

        itemMatchJobService.rescheduleSearchingLostItemMatches();

        verify(matchJobExecutor).submitLostItemMatch(20L);
        verify(lostItemRepository, never()).findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void getLostItemMatchesResult_retriesWhenFailed() {
        activeLostItem(2L);
        when(matchJobStore.find(MatchJobItemType.LOST, 2L))
                .thenReturn(Optional.of(MatchJobSnapshot.failed("error")));
        when(matchJobStore.preparePending(MatchJobItemType.LOST, 2L)).thenReturn(true);

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(2L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.FAILED);
        verify(matchJobExecutor).submitLostItemMatch(eq(2L));
    }

    @Test
    void foundFeatureCompletionRefreshesSourceAndAllActiveOppositePosts() {
        FoundItem source = mock(FoundItem.class);
        when(source.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(foundItemRepository.findById(1L)).thenReturn(Optional.of(source));
        LostItem opposite = mock(LostItem.class);
        when(opposite.getId()).thenReturn(2L);
        when(lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)).thenReturn(List.of(opposite));
        when(matchJobStore.preparePending(any(), any())).thenReturn(true);

        itemMatchJobService.refreshAfterFeaturesChanged(new ItemEmbedding.Key(ItemEmbedding.ItemType.FOUND, 1L));

        verify(matchJobExecutor).submitFoundItemMatch(1L);
        verify(matchJobExecutor).submitLostItemMatch(2L);
        verify(lostItemRepository, never()).findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void lostFeatureCompletionRefreshesSourceAndAllActiveOppositePosts() {
        LostItem source = mock(LostItem.class);
        when(source.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(lostItemRepository.findById(1L)).thenReturn(Optional.of(source));
        when(foundItemRepository.findSearchingIdsByItemStatus(ItemStatus.SEARCHING)).thenReturn(List.of(2L));
        when(matchJobStore.preparePending(any(), any())).thenReturn(true);

        itemMatchJobService.refreshAfterFeaturesChanged(new ItemEmbedding.Key(ItemEmbedding.ItemType.LOST, 1L));

        verify(matchJobExecutor).submitLostItemMatch(1L);
        verify(matchJobExecutor).submitFoundItemMatch(2L);
        verify(foundItemRepository, never()).findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(), any());
    }

    @Test
    void legacyCacheCanBeReadWithMissingCompositeFields() {
        FoundItemMatchResponse response = jsonMapper.readValue(
                "{\"locationScore\":0.7,\"foundItem\":null}", FoundItemMatchResponse.class);
        assertThat(response.getLocationScore()).isEqualTo(0.7);
        assertThat(response.getTotalScore()).isNull();
        assertThat(response.getTextScore()).isNull();
        assertThat(response.getImageScore()).isNull();
        assertThat(response.getRawImageCosine()).isNull();
        assertThat(response.getWeightsCase()).isNull();
    }

    @Test
    void compositeFieldsSurviveCacheRoundTrip() {
        FoundItemMatchResponse response = FoundItemMatchResponse.builder()
                .locationScore(0.7).textScore(0.5).imageScore(0.0).rawImageCosine(-0.2)
                .totalScore(0.38).weightsCase(MatchWeightsCase.LOCATION_TEXT_IMAGE).build();
        FoundItemMatchResponse restored = jsonMapper.readValue(
                jsonMapper.writeValueAsString(response), FoundItemMatchResponse.class);
        assertThat(restored.getTotalScore()).isEqualTo(0.38);
        assertThat(restored.getTextScore()).isEqualTo(0.5);
        assertThat(restored.getImageScore()).isZero();
        assertThat(restored.getRawImageCosine()).isEqualTo(-0.2);
        assertThat(restored.getWeightsCase()).isEqualTo(MatchWeightsCase.LOCATION_TEXT_IMAGE);
    }

    @Test
    void returnedFoundSourceIgnoresAnyPreviouslyCachedMatches() {
        FoundItem source = mock(FoundItem.class);
        when(source.getItemStatus()).thenReturn(ItemStatus.RETURNED);
        when(foundItemRepository.findById(1L)).thenReturn(Optional.of(source));

        var result = itemMatchJobService.getFoundItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(matchJobStore, matchJobExecutor);
    }

    @Test
    void returnedLostSourceIgnoresAnyPreviouslyCachedMatches() {
        LostItem source = mock(LostItem.class);
        when(source.getItemStatus()).thenReturn(ItemStatus.RETURNED);
        when(lostItemRepository.findById(1L)).thenReturn(Optional.of(source));

        var result = itemMatchJobService.getLostItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(matchJobStore, matchJobExecutor);
    }

    private void activeFoundItem(Long id) {
        FoundItem item = mock(FoundItem.class);
        when(item.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(foundItemRepository.findById(id)).thenReturn(Optional.of(item));
    }

    private void activeLostItem(Long id) {
        LostItem item = mock(LostItem.class);
        when(item.getItemStatus()).thenReturn(ItemStatus.SEARCHING);
        when(lostItemRepository.findById(id)).thenReturn(Optional.of(item));
    }
}
