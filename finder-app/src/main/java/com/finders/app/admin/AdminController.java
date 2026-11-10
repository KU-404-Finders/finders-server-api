package com.finders.app.admin;

import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.admin.AdminDtos.*;
import com.finders.common.enums.*;
import com.finders.domain.admin.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController @RequestMapping("/api/v1/admin") @RequiredArgsConstructor
@Tag(name = "Admin", description = "ADMIN 계정 전용 신고·사용자·게시글 관리")
@SecurityRequirement(name = com.finders.app.common.doc.OpenApiConstants.JWT_SCHEME)
public class AdminController {
    private final AdminService admin;
    @GetMapping("/me") @Operation(summary = "관리자 접근 확인")
    public ApiResponse<UserView> me(Principal p) { return ApiResponse.success(admin.me(p.getName()), "관리자 정보"); }
    @GetMapping("/dashboard") @Operation(summary = "관리자 대시보드", description = "미처리 신고 수와 회원·게시글 수를 반환합니다.")
    public ApiResponse<Dashboard> dashboard(Principal p) { return ApiResponse.success(admin.dashboard(p.getName()), "관리자 대시보드"); }
    @GetMapping("/reports") @Operation(summary = "신고 목록", description = "status=RECEIVED/DISMISSED/ACTION_TAKEN. 생략 시 전체. page=0, size=20 기본, 최대 100.")
    public ApiResponse<PageResult<ReportView>> reports(Principal p, @RequestParam(required = false) ReportStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(admin.reports(p.getName(), status, page, size), "신고 목록");
    }
    @GetMapping("/reports/{id}") @Operation(summary = "신고 상세")
    public ApiResponse<ReportView> report(Principal p, @PathVariable Long id) { return ApiResponse.success(admin.report(p.getName(), id), "신고 상세"); }
    @PatchMapping("/reports/{id}") @Operation(summary = "신고 처리", description = "DISMISS_REPORT/DELETE_POST/SUSPEND_USER. 처리자는 JWT로 결정하며 이력을 남깁니다. 동일 동작 재요청은 재실행하지 않습니다.")
    public ApiResponse<ReportView> process(Principal p, @PathVariable Long id, @Valid @RequestBody ProcessReportRequest request) {
        return ApiResponse.success(admin.processReport(p.getName(), id, request.action(), request.note()), "신고 처리 완료");
    }
    @GetMapping("/users") @Operation(summary = "회원 검색 및 이용 제한 상태 조회")
    public ApiResponse<PageResult<UserView>> users(Principal p, @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(admin.users(p.getName(), keyword, page, size), "회원 목록");
    }
    @GetMapping("/users/{id}") @Operation(summary = "회원 상세")
    public ApiResponse<UserView> user(Principal p, @PathVariable Long id) { return ApiResponse.success(admin.user(p.getName(), id), "회원 상세"); }
    @PatchMapping("/users/{id}/suspension") @Operation(summary = "회원 이용 제한 또는 해제", description = "suspended=true 제한, false 해제. 본인 및 관리자 계정은 제한하지 않습니다.")
    public ApiResponse<UserView> suspend(Principal p, @PathVariable Long id, @Valid @RequestBody SuspensionRequest request) {
        return ApiResponse.success(admin.setSuspension(p.getName(), id, request.suspended(), request.reason()), "회원 이용 제한 상태 변경");
    }
    @GetMapping("/posts") @Operation(summary = "게시글 관리 목록", description = "postType=FOUND/LOST 필수. 해결 완료 게시글도 포함합니다.")
    public ApiResponse<PageResult<PostView>> posts(Principal p, @RequestParam PostType postType,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(admin.posts(p.getName(), postType, page, size), "게시글 목록");
    }
    @DeleteMapping("/posts/{postType}/{id}") @Operation(summary = "관리자 게시글 삭제", description = "이미지·댓글·매칭 정리 로직을 함께 실행하고 관리자 이력을 남깁니다.")
    public ApiResponse<Void> delete(Principal p, @PathVariable PostType postType, @PathVariable Long id,
                                    @RequestParam(required = false) String note) {
        admin.deletePost(p.getName(), postType, id, note); return ApiResponse.success(null, "게시글 삭제 완료");
    }
    @GetMapping("/audit-logs") @Operation(summary = "관리자 작업 이력")
    public ApiResponse<PageResult<AuditView>> audits(Principal p,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(admin.audits(p.getName(), page, size), "관리자 작업 이력");
    }
}
