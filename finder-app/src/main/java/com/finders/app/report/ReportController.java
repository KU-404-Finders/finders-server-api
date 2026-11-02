package com.finders.app.report;

import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.report.*;
import com.finders.common.enums.ReportReason;
import com.finders.domain.report.ReportService;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
@Tag(name = "Report", description = "게시글 신고 접수 및 본인 신고 내역")
@SecurityRequirement(name = com.finders.app.common.doc.OpenApiConstants.JWT_SCHEME)
public class ReportController {
    private final ReportService reports;
    public record ReasonOption(ReportReason code, String label) {}

    @GetMapping("/reasons")
    @Operation(summary = "게시글 신고 사유", description = "사진의 다섯 선택지에 대응하는 코드와 표시 문구입니다.")
    public ApiResponse<List<ReasonOption>> reasons() {
        return ApiResponse.success(Arrays.stream(ReportReason.values())
                .map(r -> new ReasonOption(r, r.getLabel())).toList(), "신고 사유");
    }
    @PostMapping
    @Operation(summary = "게시글 신고", description = "신고자는 JWT에서 결정합니다. 동일 회원의 동일 게시물 재신고는 기존 접수를 반환합니다. "
            + "본인 게시물은 신고할 수 없고 신고 접수만으로 게시물을 삭제하지 않습니다.")
    public ApiResponse<ReportResponse> create(Principal principal, @Valid @RequestBody CreateReportRequest request) {
        return ApiResponse.success(reports.create(principal.getName(), request), "신고가 정상적으로 접수되었습니다.");
    }
    @GetMapping("/me")
    @Operation(summary = "내 신고 내역", description = "최신순, page는 0부터, 페이지당 50개. 다른 회원의 신고 내역은 제공하지 않습니다.")
    public ApiResponse<List<ReportResponse>> mine(Principal principal, @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(reports.mine(principal.getName(), page), "내 신고 내역");
    }
}
