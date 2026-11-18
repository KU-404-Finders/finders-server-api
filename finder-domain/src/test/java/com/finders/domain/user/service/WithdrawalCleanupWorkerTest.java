package com.finders.domain.user.service;

import com.finders.domain.user.domain.WithdrawalCleanup;
import com.finders.domain.user.repository.WithdrawalCleanupRepository;
import com.finders.domain.match.service.ItemMatchJobService;
import com.finders.external.redis.service.RedisService;
import com.finders.external.storage.ObjectStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

class WithdrawalCleanupWorkerTest {
    final WithdrawalCleanupRepository jobs = mock(WithdrawalCleanupRepository.class);
    final ObjectStorageService storage = mock(ObjectStorageService.class);
    final ItemMatchJobService matches = mock(ItemMatchJobService.class);
    final RedisService redis = mock(RedisService.class);
    final WithdrawalCleanupWorker worker = new WithdrawalCleanupWorker(jobs, storage, matches, redis);

    @Test void failedImageDeletionRemainsQueuedAndNextAttemptCompletesCleanup() {
        var work = WithdrawalCleanup.item("LOST", 10L, "/uploads/test.jpg");
        ReflectionTestUtils.setField(work, "id", 1L);
        when(jobs.findTop50ByNextAttemptAtBeforeOrderByIdAsc(any())).thenReturn(List.of(work));
        doThrow(new IllegalStateException("unavailable")).doNothing().when(storage).deleteIfExists(work.getImageUrl());
        worker.clean();
        assertThat(work.getNextAttemptAt()).isAfter(Instant.now());
        verify(jobs).save(work); verify(jobs, never()).deleteById(1L); verifyNoInteractions(matches);
        worker.clean();
        verify(matches).deleteLostItemMatchJob(10L);
        verify(matches).rescheduleSearchingFoundItemMatches();
        verify(jobs).deleteById(1L);
    }

    @Test void delayedRefreshCleanupTargetsOnlyOldAccountIdAndRetriesRedisFailure() {
        var work = WithdrawalCleanup.account(10L); ReflectionTestUtils.setField(work, "id", 2L);
        when(jobs.findTop50ByNextAttemptAtBeforeOrderByIdAsc(any())).thenReturn(List.of(work));
        doThrow(new IllegalStateException("unavailable")).doNothing().when(redis).deleteValues("RT:USER:10");
        worker.clean(); verify(jobs).save(work); verify(jobs, never()).deleteById(2L);
        worker.clean(); verify(jobs).deleteById(2L);
        verify(redis, times(2)).deleteValues("RT:USER:10");
        verifyNoMoreInteractions(redis); verifyNoInteractions(storage, matches);
    }
}
