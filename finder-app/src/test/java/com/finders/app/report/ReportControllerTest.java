package com.finders.app.report;

import com.finders.app.common.exception.GlobalExceptionHandler;
import com.finders.common.dto.report.*;
import com.finders.common.enums.*;
import com.finders.domain.report.ReportService;
import com.finders.domain.block.UserBlockService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.Instant;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportControllerTest {
    final ReportService reports = mock(ReportService.class);
    final UserBlockService blocks = mock(UserBlockService.class);
    final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new ReportController(reports), new UserBlockController(blocks))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test void reportUsesAuthenticatedEmailAndReturnsReceipt() throws Exception {
        var request = new CreateReportRequest(PostType.FOUND, 1L, ReportReason.OTHER, null);
        var receipt = new ReportResponse(8L, PostType.FOUND, 1L, "검은 지갑", 2L,
                ReportReason.OTHER, "기타", null, "RECEIVED", Instant.parse("2026-10-27T08:00:00Z"));
        when(reports.create("alice", request)).thenReturn(receipt);
        mvc.perform(post("/api/v1/reports").principal(() -> "alice").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postType\":\"FOUND\",\"postId\":1,\"reason\":\"OTHER\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(8)).andExpect(jsonPath("$.data.status").value("RECEIVED"));
        verify(reports).create("alice", request);
    }
    @Test void invalidReasonAndMissingFieldsReturn400BeforeSaving() throws Exception {
        for (String json : new String[]{"{}", "{\"postType\":\"FOUND\",\"postId\":1,\"reason\":\"INVALID\"}",
                "{\"postType\":\"FOUND\",\"postId\":0,\"reason\":\"OTHER\"}"}) {
            mvc.perform(post("/api/v1/reports").principal(() -> "alice").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
        }
        verifyNoInteractions(reports);
    }
    @Test void reasonsMatchFiveDialogOptions() throws Exception {
        mvc.perform(get("/api/v1/reports/reasons").principal(() -> "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[0].code").value("SPAM_ADVERTISEMENT"))
                .andExpect(jsonPath("$.data[0].label").value("스팸 또는 광고성 게시글"))
                .andExpect(jsonPath("$.data[4].code").value("OTHER"));
    }
    @Test void blockAndUnblockCannotSpecifyAnotherActor() throws Exception {
        when(blocks.block("alice", 2L)).thenReturn(new BlockResponse(2L, Instant.parse("2026-10-27T08:00:00Z"), "채팅테스트B"));
        mvc.perform(post("/api/v1/users/2/block").principal(() -> "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.blockedUserId").value(2))
                .andExpect(jsonPath("$.data.blockedUserName").value("채팅테스트B"));
        mvc.perform(delete("/api/v1/users/2/block").principal(() -> "alice"))
                .andExpect(status().isOk());
        verify(blocks).block("alice", 2L);
        verify(blocks).unblock("alice", 2L);
    }

    @Test void blockListIncludesServerProvidedNames() throws Exception {
        when(blocks.mine("alice", 0)).thenReturn(java.util.List.of(
                new BlockResponse(2L, Instant.parse("2026-10-27T08:00:00Z"), "채팅테스트B")));
        mvc.perform(get("/api/v1/users/me/blocks").principal(() -> "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].blockedUserId").value(2))
                .andExpect(jsonPath("$.data[0].createdAt").value("2026-10-27T08:00:00Z"))
                .andExpect(jsonPath("$.data[0].blockedUserName").value("채팅테스트B"));
        verify(blocks).mine("alice", 0);
    }
}
