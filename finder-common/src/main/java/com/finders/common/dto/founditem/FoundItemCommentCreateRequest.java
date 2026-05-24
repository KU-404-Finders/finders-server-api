package com.finders.common.dto.founditem;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(name = "FoundItemCommentCreateRequest", description = "습득물 댓글 작성 요청")
@Getter
@NoArgsConstructor
public class FoundItemCommentCreateRequest {

    @Schema(description = "댓글 내용", example = "제가 보관 중인 물건과 비슷해 보입니다.", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "댓글 내용은 필수입니다.")
    @Size(min = 1, max = 1000, message = "댓글은 1자 이상 1000자 이하여야 합니다.")
    private String content;
}
