package com.finders.app.user.controller;

import com.finders.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@Tag(name = "User", description = "사용자 정보")
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    @Operation(summary = "내 정보 조회", description = "JWT 인증된 사용자의 기본 정보를 조회합니다.")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMyInfo(Authentication authentication) {

        // 필터에서 주입해둔 이메일 꺼내기
        String email = authentication.getName();

        // TODO: 실제로는 UserRepository를 조회해서 이름(name), 분실/습득 등록 건수 등을 가져와야 함
        // 현재는 인증 필터 테스트가 목적이므로 간단한 Map으로 반환
        Map<String, Object> data = new HashMap<>();
        data.put("email", email);
        data.put("message", "환영합니다! JWT 인증 보안 검색대를 무사히 통과하셨습니다.");

        return ResponseEntity.ok(ApiResponse.success(data, "사용자 정보 조회 성공"));
    }
}