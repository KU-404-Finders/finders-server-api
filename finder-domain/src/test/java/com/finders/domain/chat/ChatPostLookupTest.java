package com.finders.domain.chat;

import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.user.domain.User;
import org.junit.jupiter.api.Test;
import java.util.*;
import static com.finders.common.enums.ChatPostType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatPostLookupTest {
    final FoundItemRepository found = mock(FoundItemRepository.class);
    final LostItemRepository lost = mock(LostItemRepository.class);
    final ChatPostLookup lookup = new ChatPostLookup(found, lost);

    @Test void sameNumericIdResolvesAgainstTheRightTableAndActualOwner() {
        var owner = mock(User.class);
        when(owner.getId()).thenReturn(20L);
        var f = mock(FoundItem.class);
        when(f.getUser()).thenReturn(owner); when(f.getTitle()).thenReturn("습득한 지갑");
        var l = mock(LostItem.class);
        when(l.getUser()).thenReturn(owner); when(l.getTitle()).thenReturn("분실한 가방");
        when(found.findById(7L)).thenReturn(Optional.of(f));
        when(lost.findById(7L)).thenReturn(Optional.of(l));
        assertThat(lookup.require(FOUND, 7L)).isEqualTo(new ChatPostLookup.PostInfo(20L, "습득한 지갑"));
        assertThat(lookup.require(LOST, 7L)).isEqualTo(new ChatPostLookup.PostInfo(20L, "분실한 가방"));
        assertThatThrownBy(() -> lookup.require(FOUND, 999L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lookup.require(null, 7L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lookup.require(FOUND, 0L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void listBatchesPostTitleLookupsAndKeepsTypesDistinct() {
        var f = mock(FoundItem.class);
        when(f.getId()).thenReturn(7L); when(f.getTitle()).thenReturn("습득물 최신 제목");
        var l = mock(LostItem.class);
        when(l.getId()).thenReturn(7L); when(l.getTitle()).thenReturn("분실물 최신 제목");
        when(found.findAllById(List.of(7L))).thenReturn(List.of(f));
        when(lost.findAllById(List.of(7L))).thenReturn(List.of(l));
        var titles = lookup.titles(List.of(new ChatRoom(1L, 2L, FOUND, 7L, "old"),
                new ChatRoom(1L, 3L, FOUND, 7L, "old"), new ChatRoom(1L, 2L, LOST, 7L, "old"),
                new ChatRoom(1L, 2L)));
        assertThat(titles).containsEntry(new ChatPostLookup.Key(FOUND, 7L), "습득물 최신 제목")
                .containsEntry(new ChatPostLookup.Key(LOST, 7L), "분실물 최신 제목");
        verify(found).findAllById(List.of(7L));
        verify(lost).findAllById(List.of(7L));
        verifyNoMoreInteractions(found, lost);
    }
}
