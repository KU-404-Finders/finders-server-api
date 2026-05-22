package com.finders.common.dto.match;

import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.enums.MatchResultStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

/**
 * GET /api/v1/found-items/{id}/matches 의 응답 body 안 data 객체 형태.
 *
 * 예전에는 data가 List 였지만, 지금은 status + matches 래퍼입니다.
 * Controller가 status를 보고 202/200/503 HTTP 코드를 골라줍니다.
 */
@Schema(name = "FoundItemMatchesResult", description = "습득물 위치 매칭 조회 결과")
@Getter
@Builder
public class FoundItemMatchesResult {

    @Schema(description = "CALCULATING: 계산 중, COMPLETED: 완료, FAILED: 실패")
    private final MatchResultStatus status;

    @Schema(description = "매칭된 분실물 후보. COMPLETED일 때만 의미 있음. 계산 중이면 빈 배열.")
    private final List<LostItemMatchResponse> matches;

    /** ItemMatchJobService가 Redis가 PENDING/RUNNING일 때 만드는 응답. */
    public static FoundItemMatchesResult calculating() {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.CALCULATING)
                .matches(List.of())
                .build();
    }

    /** Redis COMPLETED + JSON 역직렬화 후 Controller가 200으로 내려줄 때. */
    public static FoundItemMatchesResult completed(List<LostItemMatchResponse> matches) {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.COMPLETED)
                .matches(matches)
                .build();
    }

    /** Redis FAILED일 때. Controller는 503 + 이 객체를 내려줌. */
    public static FoundItemMatchesResult failed() {
        return FoundItemMatchesResult.builder()
                .status(MatchResultStatus.FAILED)
                .matches(List.of())
                .build();
    }
}
