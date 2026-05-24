package com.finders.common.dto.lostitem;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Schema(name = "LostItemCommentResponse", description = "분실물 댓글 응답")
@Getter
@Builder
public class LostItemCommentResponse {

    @Schema(description = "댓글 ID", example = "1")
    private final Long id;

    @Schema(description = "작성자 사용자 ID", example = "3")
    private final Long authorUserId;

    @Schema(description = "작성자 닉네임/이름", example = "홍길동")
    private final String authorName;

    @Schema(description = "댓글 내용")
    private final String content;

    @Schema(description = "작성 시각")
    private final LocalDateTime createdAt;
}
