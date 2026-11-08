package com.finders.domain.match.service;

import com.finders.domain.match.store.MatchJobItemType;
import com.finders.domain.match.store.MatchJobStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ItemMatchJobRunnerTest {
    @Mock MatchJobStore store;
    @Mock ItemMatchCalculator calculator;
    private ItemMatchJobRunner runner;

    @BeforeEach
    void setUp() {
        runner = new ItemMatchJobRunner(store, calculator, JsonMapper.builder().build());
    }

    @Test
    void featureCompletionDuringRunningTriggersAnotherCalculation() {
        when(store.tryAcquireWorkerLock(MatchJobItemType.FOUND, 1L)).thenReturn(true);
        when(store.tryStartRunning(MatchJobItemType.FOUND, 1L)).thenReturn(true);
        when(store.releaseWorkerLockAndPrepareRefresh(MatchJobItemType.FOUND, 1L)).thenReturn(true, false);
        when(calculator.calculateForFoundItem(1L)).thenReturn(List.of());

        runner.runFoundItemMatch(1L);

        verify(calculator, times(2)).calculateForFoundItem(1L);
        verify(store, times(2)).saveCompleted(MatchJobItemType.FOUND, 1L, "[]");
        verify(store, times(2)).releaseWorkerLockAndPrepareRefresh(MatchJobItemType.FOUND, 1L);
    }

    @Test
    void refreshIsPreservedEvenIfTheOldCalculationFailed() {
        when(store.tryAcquireWorkerLock(MatchJobItemType.LOST, 1L)).thenReturn(true);
        when(store.tryStartRunning(MatchJobItemType.LOST, 1L)).thenReturn(true);
        when(store.releaseWorkerLockAndPrepareRefresh(MatchJobItemType.LOST, 1L)).thenReturn(true, false);
        when(calculator.calculateForLostItem(1L)).thenThrow(new IllegalStateException("old calculation")).thenReturn(List.of());

        runner.runLostItemMatch(1L);

        verify(store).saveFailed(MatchJobItemType.LOST, 1L, "old calculation");
        verify(store).saveCompleted(MatchJobItemType.LOST, 1L, "[]");
    }

    @Test
    void anotherWorkerCanTakeOverThePreparedRefresh() {
        when(store.tryAcquireWorkerLock(MatchJobItemType.FOUND, 1L)).thenReturn(true, false);
        when(store.tryStartRunning(MatchJobItemType.FOUND, 1L)).thenReturn(true);
        when(store.releaseWorkerLockAndPrepareRefresh(MatchJobItemType.FOUND, 1L)).thenReturn(true);
        when(calculator.calculateForFoundItem(1L)).thenReturn(List.of());

        runner.runFoundItemMatch(1L);

        verify(calculator).calculateForFoundItem(1L);
        verify(store).releaseWorkerLockAndPrepareRefresh(MatchJobItemType.FOUND, 1L);
    }
}
