package com.finders.common.dto.user;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import java.util.List;

@Schema(name = "MyFoundItemsResponse", description = "내 습득물 목록 응답")
@Getter
@Builder
@Jacksonized
public class MyFoundItemsResponse {

    @Schema(description = "등록한 습득물 개수", example = "2")
    private final int count;

    @Schema(description = "습득물 목록")
    private final List<FoundItemSummaryResponse> items;
}
