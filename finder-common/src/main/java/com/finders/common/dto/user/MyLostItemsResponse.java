package com.finders.common.dto.user;

import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import java.util.List;

@Schema(name = "MyLostItemsResponse", description = "내 분실물 목록 응답")
@Getter
@Builder
@Jacksonized
public class MyLostItemsResponse {

    @Schema(description = "등록한 분실물 개수", example = "1")
    private final int count;

    @Schema(description = "분실물 목록")
    private final List<LostItemSummaryResponse> items;
}
