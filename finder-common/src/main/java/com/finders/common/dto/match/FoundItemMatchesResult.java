package com.finders.common.dto.match;

import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.enums.MatchResultStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Schema(name = "FoundItemMatchesResult", description = "습득물 위치 매칭 조회 결과")
@Getter
@Builder
public class FoundItemMatchesResult {

    @Schema(description = "CALCULATING: 계산 중, COMPLETED: 완료, FAILED: 실패")
    private final MatchResultStatus status;

    @Schema(description = "매칭 후보 (COMPLETED일 때만 채워짐)")
    private final List<LostItemMatchResponse> matches;

    public static FoundItemMatchesResult calculating() {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.CALCULATING)
                .matches(List.of())
                .build();
    }

    public static FoundItemMatchesResult completed(List<LostItemMatchResponse> matches) {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.COMPLETED)
                .matches(matches)
                .build();
    }

    public static FoundItemMatchesResult failed() {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.FAILED)
                .matches(List.of())
                .build();
    }
}
