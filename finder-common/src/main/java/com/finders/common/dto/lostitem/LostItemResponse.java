package com.finders.common.dto.lostitem;

import com.finders.common.enums.FoundStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

@Schema(name = "LostItemResponse", description = "분실물 상세 응답")
@Getter
@Builder
public class LostItemResponse {

    @Schema(description = "분실물 ID")
    private final Long id;

    @Schema(description = "작성자 ID")
    private final Long userId;

    @Schema(description = "제목")
    private final String title;

    @Schema(description = "분류")
    private final String kind;

    @Schema(description = "상세 내용")
    private final String content;

    @Schema(description = "이미지 URL (없으면 null)")
    private final String imageUrl;

    @Schema(description = "분실물 처리 상태 (SEARCHING: 찾는 중, RETURNED: 찾음/해결)")
    private final FoundStatus foundStatus;

    @Schema(description = "건물 내 추정 위치")
    private final List<LostItemIndoorResponse> indoorSpots;

    @Schema(description = "실외 추정 경로 점들")
    private final List<LostItemOutdoorResponse> outdoorPoints;

    @Schema(description = "등록 시각")
    private final LocalDateTime createdAt;

    @Schema(description = "수정 시각")
    private final LocalDateTime updatedAt;
}
