package com.finders.common.dto.lostitem;

import com.finders.common.validation.ValidLostItemLocations;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Schema(name = "LostItemCreateRequest", description = "분실물 등록 JSON 파트")
@ValidLostItemLocations
@Getter
@NoArgsConstructor
public class LostItemCreateRequest {

    @Schema(description = "제목", example = "검은 지갑 분실", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "제목은 필수입니다.")
    @Size(min = 2, max = 100, message = "제목은 2자 이상 100자 이하여야 합니다.")
    private String title;

    @Schema(description = "분류", example = "지갑", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "분류는 필수입니다.")
    @Size(min = 1, max = 50, message = "분류는 1자 이상 50자 이하여야 합니다.")
    private String kind;

    @Schema(description = "상세 내용", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "상세 내용은 필수입니다.")
    @Size(min = 5, max = 2000, message = "상세 내용은 5자 이상 2000자 이하여야 합니다.")
    private String content;

    @Schema(description = "건물 내 추정 위치 (최대 3개)")
    @Size(max = 3, message = "건물 내 위치는 최대 3개까지 등록할 수 있습니다.")
    @Valid
    private List<LostItemIndoorRequest> indoorSpots;

    @Schema(description = "실외 추정 경로 점들 (최대 10개, 순서대로 경로)")
    @Size(max = 10, message = "실외 경로 점은 최대 10개까지 등록할 수 있습니다.")
    @Valid
    private List<LostItemOutdoorRequest> outdoorPoints;
}
