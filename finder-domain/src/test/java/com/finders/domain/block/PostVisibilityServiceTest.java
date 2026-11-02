package com.finders.domain.block;

import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostVisibilityServiceTest {
    final UserBlockService blocks = mock(UserBlockService.class);
    final FoundItemRepository found = mock(FoundItemRepository.class);
    final LostItemRepository lost = mock(LostItemRepository.class);
    final PostVisibilityService visibility = new PostVisibilityService(blocks, found, lost);

    @Test void hidesOnlyBlockedAuthorsForAuthenticatedViewerAndKeepsAnonymousPublicAccess() {
        when(blocks.blockedIds("a")).thenReturn(List.of(2L));
        when(found.findHiddenPostIds(List.of(1L, 3L), List.of(2L))).thenReturn(List.of(3L));
        when(lost.findHiddenPostIds(List.of(1L, 3L), List.of(2L))).thenReturn(List.of(1L));
        assertThat(visibility.hiddenFoundIds("a", List.of(1L, 3L))).containsExactly(3L);
        assertThat(visibility.hiddenLostIds("a", List.of(1L, 3L))).containsExactly(1L);
        assertThatThrownBy(() -> visibility.requireVisibleAuthor("a", 2L)).isInstanceOf(ResponseStatusException.class);
        visibility.requireVisibleAuthor("a", 3L);
        clearInvocations(blocks, found, lost);
        assertThat(visibility.hiddenFoundIds(null, List.of(1L, 3L))).isEmpty();
        visibility.requireVisibleAuthor(null, 2L);
        verifyNoInteractions(blocks, found, lost);
    }
}
