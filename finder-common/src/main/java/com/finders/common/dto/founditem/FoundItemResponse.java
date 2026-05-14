package com.finders.common.dto.founditem;

import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.FoundStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Schema(name = "FoundItemResponse", description = "습득물 상세 응답")
@Getter
@Builder
public class FoundItemResponse {

    @Schema(description = "습득물 ID", example = "1")
    private final Long id;

    @Schema(description = "작성자 ID", example = "3")
    private final Long userId;

    @Schema(description = "제목", example = "검은 지갑 습득")
    private final String title;

    @Schema(description = "분류", example = "지갑")
    private final String kind;

    @Schema(description = "상세 내용")
    private final String content;

    @Schema(description = "이미지 URL")
    private final String imageUrl;

    @Schema(description = "습득물 처리 상태")
    private final FoundStatus foundStatus;

    @Schema(description = "위치 유형 (INDOOR, OUTDOOR)")
    private final FoundLocationType locationType;

    @Schema(description = "건물명 (INDOOR only)")
    private final String buildingName;

    @Schema(description = "층수 (INDOOR only)")
    private final Integer floor;

    @Schema(description = "위도 (OUTDOOR only)")
    private final Double latitude;

    @Schema(description = "경도 (OUTDOOR only)")
    private final Double longitude;

    @Schema(description = "등록 시각")
    private final LocalDateTime createdAt;

    @Schema(description = "수정 시각")
    private final LocalDateTime updatedAt;

}
