package com.finders.app.report;

import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.report.BlockResponse;
import com.finders.domain.block.UserBlockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "UserBlock", description = "사용자 차단 및 해제")
@SecurityRequirement(name = com.finders.app.common.doc.OpenApiConstants.JWT_SCHEME)
public class UserBlockController {
    private final UserBlockService blocks;

    @PostMapping("/{userId}/block")
    @Operation(summary = "사용자 차단", description = "반복 요청은 기존 차단을 반환합니다. 차단자의 로그인 게시물 조회에서 대상 게시물을 숨기고 "
            + "양쪽 새 채팅 생성·전송·방 구독을 제한합니다. 기존 대화는 보존합니다.")
    public ApiResponse<BlockResponse> block(Principal principal, @PathVariable Long userId) {
        return ApiResponse.success(blocks.block(principal.getName(), userId), "사용자가 차단되었습니다.");
    }
    @DeleteMapping("/{userId}/block")
    @Operation(summary = "사용자 차단 해제", description = "본인이 설정한 차단만 해제합니다. 상대도 차단했다면 상대의 차단은 유지됩니다.")
    public ApiResponse<Void> unblock(Principal principal, @PathVariable Long userId) {
        blocks.unblock(principal.getName(), userId);
        return ApiResponse.success(null, "차단이 해제되었습니다.");
    }
    @GetMapping("/me/blocks")
    @Operation(summary = "내 차단 목록", description = "최신순, page는 0부터, 페이지당 50개.")
    public ApiResponse<List<BlockResponse>> mine(Principal principal, @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(blocks.mine(principal.getName(), page), "내 차단 목록");
    }
}
