package com.finders.app.auth.controller;

import com.finders.domain.user.service.EmailAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth/email")
@RequiredArgsConstructor
public class EmailAuthController {

    private final EmailAuthService emailAuthService;

    /**
     * 1. 인증번호 발송 요청
     * [POST] /api/v1/auth/email/send?email=example@konkuk.ac.kr
     */
    @PostMapping("/send")
    public ResponseEntity<String> sendCode(@RequestParam String email) {
        emailAuthService.sendVerificationCode(email);
        return ResponseEntity.ok("인증번호가 발송되었습니다.");
    }

    /**
     * 2. 인증번호 검증 요청
     * [POST] /api/v1/auth/email/verify?email=example@konkuk.ac.kr&code=123456
     */
    @PostMapping("/verify")
    public ResponseEntity<String> verifyCode(@RequestParam String email, @RequestParam String code) {
        boolean isVerified = emailAuthService.verifyCode(email, code);

        if (isVerified) {
            return ResponseEntity.ok("인증에 성공하였습니다.");
        } else {
            return ResponseEntity.status(400).body("인증번호가 일치하지 않거나 만료되었습니다.");
        }
    }
}