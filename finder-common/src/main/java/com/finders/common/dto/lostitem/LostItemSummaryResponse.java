package com.finders.common.dto.lostitem;

import com.finders.common.enums.ItemStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import java.time.LocalDateTime;

@Schema(name = "LostItemSummaryResponse", description = "분실물 목록 응답")
@Getter
@Builder
@Jacksonized
public class LostItemSummaryResponse {

    @Schema(description = "분실물 ID", example = "1")
    private final Long id;

    @Schema(description = "제목", example = "에어팟 분실했습니다..")
    private final String title;

    @Schema(description = "분류", example = "이어폰")
    private final String kind;

    @Schema(description = "이미지 URL")
    private final String imageUrl;

    @Schema(description = "분실물 처리 상태 (SEARCHING: 찾는 중, RETURNED: 해결 완료)")
    private final ItemStatus itemStatus;

    @Schema(description = "등록 시각")
    private final LocalDateTime createdAt;
}
