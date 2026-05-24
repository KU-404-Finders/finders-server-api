package com.finders.common.dto.founditem;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(name = "FoundItemCommentUpdateRequest", description = "습득물 댓글 수정 요청")
@Getter
@NoArgsConstructor
public class FoundItemCommentUpdateRequest {

    @Schema(description = "수정할 댓글 내용", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "댓글 내용은 필수입니다.")
    @Size(min = 1, max = 1000, message = "댓글은 1자 이상 1000자 이하여야 합니다.")
    private String content;
}
