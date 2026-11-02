package com.finders.app.report;

import com.finders.app.common.exception.GlobalExceptionHandler;
import com.finders.app.founditem.controller.FoundItemController;
import com.finders.app.lostitem.controller.LostItemController;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
import com.finders.domain.block.PostVisibilityService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BlockedPostVisibilityControllerTest {
    @Test void listFiltersPostsUsingCurrentViewerButAllowsAnonymousListing() throws Exception {
        var found = mock(FoundItemService.class);
        var lost = mock(LostItemService.class);
        var visibility = mock(PostVisibilityService.class);
        when(found.listSearching()).thenReturn(List.of(FoundItemSummaryResponse.builder().id(1L).build(),
                FoundItemSummaryResponse.builder().id(2L).build()));
        when(lost.listSearching()).thenReturn(List.of(LostItemSummaryResponse.builder().id(1L).build(),
                LostItemSummaryResponse.builder().id(2L).build()));
        when(visibility.hiddenFoundIds("alice", List.of(1L, 2L))).thenReturn(Set.of(2L));
        when(visibility.hiddenLostIds("alice", List.of(1L, 2L))).thenReturn(Set.of(1L));
        var mvc = MockMvcBuilders.standaloneSetup(new FoundItemController(found, visibility),
                new LostItemController(lost, visibility)).setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/v1/found-items").principal(() -> "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(1));
        mvc.perform(get("/api/v1/lost-items").principal(() -> "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(2));
        mvc.perform(get("/api/v1/found-items"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
    }
}
