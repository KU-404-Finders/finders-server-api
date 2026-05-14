package com.finders.common.dto.founditem;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(name = "FoundItemCreateRequest", description = "습득물 등록 JSON 파트")
@Getter
@NoArgsConstructor
public class FoundItemCreateRequest {

    @Schema(description = "제목", example = "검은 지갑 습득", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "제목은 필수입니다.")
    @Size(min = 2, max = 100, message = "제목은 2자 이상 100자 이하여야 합니다.")
    private String title;

    @Schema(description = "분류", example = "지갑", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "분류는 필수입니다.")
    @Size(min = 1, max = 50, message = "분류는 1자 이상 50자 이하여야 합니다.")
    private String kind;

    @Schema(description = "상세 내용", example = "행정관 1층 로비에서 검은색 지갑을 주웠습니다.", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "상세 내용은 필수입니다.")
    @Size(min = 5, max = 2000, message = "상세 내용은 5자 이상 2000자 이하여야 합니다.")
    private String content;

    @Schema(description = "습득 위치", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "위치 정보는 필수입니다.")
    @Valid
    private FoundItemLocationRequest location;

}
