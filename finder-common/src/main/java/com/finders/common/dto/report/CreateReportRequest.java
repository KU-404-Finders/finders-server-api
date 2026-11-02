package com.finders.common.dto.report;

import com.finders.common.enums.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record CreateReportRequest(
        @Schema(description = "게시물 종류", example = "FOUND") @NotNull PostType postType,
        @Schema(description = "게시물 ID", example = "1") @NotNull @Positive Long postId,
        @Schema(description = "신고 사유 코드", example = "SPAM_ADVERTISEMENT") @NotNull ReportReason reason,
        @Schema(description = "추가 설명 (선택, 최대 1000자)") @Size(max = 1000) String detail) {}
