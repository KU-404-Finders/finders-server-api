package com.finders.app.auth.controller;

import com.finders.domain.user.service.UserWithdrawalService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class UserWithdrawalController {

    private final UserWithdrawalService userWithdrawalService;

    /**
     * todo:
     * 현재는 테스트 편의를 위해 Query Parameter로 이메일을 받지만,
     * 실제 서비스에서는 인증된 사용자의 정보를 세션/토큰에서 가져와야 합니다.
     */
    @DeleteMapping("/withdraw")
    public ResponseEntity<String> withdraw(@RequestParam String email) {
        userWithdrawalService.withdraw(email);
        return ResponseEntity.ok("사용자 탈퇴 및 데이터 삭제가 완료되었습니다.");
    }
}