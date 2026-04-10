package com.finders.app.auth.controller;

import com.finders.common.dto.UserJoinRequest;
import com.finders.domain.user.service.UserJoinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class UserJoinController {

    private final UserJoinService userJoinService;

    /**
     * 회원가입 요청
     * @Valid를 통해 DTO에 정의한 정규식(비밀번호 6자, 이름 한글 등)을 검증합니다.
     */
    @PostMapping("/join")
    public ResponseEntity<String> join(@Valid @RequestBody UserJoinRequest request) {
        userJoinService.join(request);
        return ResponseEntity.ok("회원가입이 완료되었습니다.");
    }
}