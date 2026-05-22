package com.finders.common.dto.match;

import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.enums.MatchResultStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

/**
 * GET /api/v1/lost-items/{id}/matches 의 응답 data 형태.
 * FoundItemMatchesResult와 대칭 구조 (습득물 후보 vs 분실물 기준).
 */
@Schema(name = "LostItemMatchesResult", description = "분실물 위치 매칭 조회 결과")
@Getter
@Builder
public class LostItemMatchesResult {

    @Schema(description = "CALCULATING / COMPLETED / FAILED")
    private final MatchResultStatus status;

    @Schema(description = "매칭된 습득물 후보 목록")
    private final List<FoundItemMatchResponse> matches;

    public static LostItemMatchesResult calculating() {
        return LostItemMatchesResult.builder()
                .status(MatchResultStatus.CALCULATING)
                .matches(List.of())
                .build();
    }

    public static LostItemMatchesResult completed(List<FoundItemMatchResponse> matches) {
        return LostItemMatchesResult.builder()
                .status(MatchResultStatus.COMPLETED)
                .matches(matches)
                .build();
    }

    public static LostItemMatchesResult failed() {
        return LostItemMatchesResult.builder()
                .status(MatchResultStatus.FAILED)
                .matches(List.of())
                .build();
    }
}
