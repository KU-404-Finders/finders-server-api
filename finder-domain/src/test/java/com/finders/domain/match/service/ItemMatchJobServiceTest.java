package com.finders.domain.match.service;

import tools.jackson.databind.json.JsonMapper;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.common.enums.MatchResultStatus;
import java.time.LocalDateTime;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobSnapshot;
import com.finders.domain.match.store.MatchJobStore;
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
import org.mockito.ArgumentCaptor;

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
        when(foundItemRepository.existsById(1L)).thenReturn(true);
        when(matchJobStore.find(MatchJobItemType.FOUND, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.pending()));

        FoundItemMatchesResult result = itemMatchJobService.getFoundItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.CALCULATING);
    }

    @Test
    void getFoundItemMatchesResult_returnsCompletedMatches() {
        String json = jsonMapper.writeValueAsString(List.of());

        when(foundItemRepository.existsById(1L)).thenReturn(true);
        when(matchJobStore.find(MatchJobItemType.FOUND, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.completed(json)));

        FoundItemMatchesResult result = itemMatchJobService.getFoundItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).isEmpty();
    }

    @Test
    void getLostItemMatchesResult_schedulesWhenSnapshotMissing() {
        when(lostItemRepository.existsById(2L)).thenReturn(true);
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

        when(lostItemRepository.existsById(1L)).thenReturn(true);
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

        when(lostItemRepository.existsById(1L)).thenReturn(true);
        when(foundItemRepository.findById(1L)).thenReturn(Optional.of(activeFoundItem));
        when(matchJobStore.find(MatchJobItemType.LOST, 1L))
                .thenReturn(Optional.of(MatchJobSnapshot.completed(json)));

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
        assertThat(result.getMatches()).hasSize(1);
        assertThat(result.getMatches().getFirst().getLocationScore()).isEqualTo(1.0);
    }

    @Test
    void rescheduleSearchingFoundItemMatches_usesSearchingStatusAnd30DayCutoff() {
        FoundItem recent = mock(FoundItem.class);
        when(recent.getId()).thenReturn(10L);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        when(foundItemRepository.findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(ItemStatus.SEARCHING), cutoffCaptor.capture()))
                .thenReturn(List.of(recent));
        when(matchJobStore.preparePending(MatchJobItemType.FOUND, 10L)).thenReturn(true);

        itemMatchJobService.rescheduleSearchingFoundItemMatches();

        LocalDateTime cutoff = cutoffCaptor.getValue();
        assertThat(cutoff).isBefore(LocalDateTime.now().minusDays(29));
        assertThat(cutoff).isAfter(LocalDateTime.now().minusDays(31));
        verify(matchJobExecutor).submitFoundItemMatch(10L);
    }

    @Test
    void rescheduleSearchingLostItemMatches_usesSearchingStatusAnd30DayCutoff() {
        LostItem recent = mock(LostItem.class);
        when(recent.getId()).thenReturn(20L);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        when(lostItemRepository.findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(ItemStatus.SEARCHING), cutoffCaptor.capture()))
                .thenReturn(List.of(recent));
        when(matchJobStore.preparePending(MatchJobItemType.LOST, 20L)).thenReturn(true);

        itemMatchJobService.rescheduleSearchingLostItemMatches();

        LocalDateTime cutoff = cutoffCaptor.getValue();
        assertThat(cutoff).isBefore(LocalDateTime.now().minusDays(29));
        assertThat(cutoff).isAfter(LocalDateTime.now().minusDays(31));
        verify(matchJobExecutor).submitLostItemMatch(20L);
    }

    @Test
    void getLostItemMatchesResult_retriesWhenFailed() {
        when(lostItemRepository.existsById(2L)).thenReturn(true);
        when(matchJobStore.find(MatchJobItemType.LOST, 2L))
                .thenReturn(Optional.of(MatchJobSnapshot.failed("error")));
        when(matchJobStore.preparePending(MatchJobItemType.LOST, 2L)).thenReturn(true);

        LostItemMatchesResult result = itemMatchJobService.getLostItemMatchesResult(2L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.FAILED);
        verify(matchJobExecutor).submitLostItemMatch(eq(2L));
    }
}
