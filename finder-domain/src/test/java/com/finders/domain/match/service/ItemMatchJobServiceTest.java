package com.finders.domain.match.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.MatchJobPhase;
import com.finders.common.enums.MatchResultStatus;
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

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
    private ObjectMapper objectMapper = new ObjectMapper();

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
    void getFoundItemMatchesResult_returnsCompletedMatches() throws Exception {
        String json = objectMapper.writeValueAsString(List.of());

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
