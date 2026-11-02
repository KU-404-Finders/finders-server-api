package com.finders.app.common.exception;

import com.finders.app.founditem.controller.FoundItemController;
import com.finders.app.lostitem.controller.LostItemController;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private LostItemService lostItemService;
    private FoundItemService foundItemService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        lostItemService = mock(LostItemService.class);
        foundItemService = mock(FoundItemService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new LostItemController(lostItemService, mock(com.finders.domain.block.PostVisibilityService.class)),
                        new FoundItemController(foundItemService, mock(com.finders.domain.block.PostVisibilityService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/lost-items/not-a-number",
            "/api/v1/found-items/not-a-number",
            "/api/v1/lost-items/9223372036854775808",
            "/api/v1/found-items/9223372036854775808",
            "/api/v1/lost-items/not-a-number/matches",
            "/api/v1/found-items/not-a-number/matches"
    })
    void invalidId_returnsBadRequestWithoutCallingService(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("요청 파라미터 형식이 올바르지 않습니다."))
                .andExpect(jsonPath("$.errors.id").value("올바른 형식의 값을 입력해 주세요."))
                .andExpect(jsonPath("$.data").doesNotExist());

        verifyNoInteractions(lostItemService, foundItemService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"lost-items", "found-items"})
    void validButMissingId_preservesNotFoundResponse(String resource) throws Exception {
        when(lostItemService.getById(42L))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "분실물 없음"));
        when(foundItemService.getById(42L))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "습득물 없음"));

        mockMvc.perform(get("/api/v1/" + resource + "/42"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(resource.equals("lost-items") ? "분실물 없음" : "습득물 없음"));

        if (resource.equals("lost-items")) {
            verify(lostItemService).getById(42L);
            verifyNoInteractions(foundItemService);
        } else {
            verify(foundItemService).getById(42L);
            verifyNoInteractions(lostItemService);
        }
    }
}
