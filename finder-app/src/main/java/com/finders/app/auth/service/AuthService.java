package com.finders.app.auth.service;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.common.dto.LoginRequest;
import com.finders.common.dto.LoginResponse;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.redis.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;
    private final RedisService redisService;

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        // 1. 사용자 조회 (이메일)
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new IllegalArgumentException("가입되지 않은 이메일입니다."));

        // 2. 비밀번호 검증
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new IllegalArgumentException("비밀번호가 일치하지 않습니다.");
        }

        // 3. Tokens 발급
        String accessToken = jwtProvider.createAccessToken(user.getEmail());
        String refreshToken = jwtProvider.createRefreshToken(user.getEmail());

        // 4. Refresh Token을 Redis에 저장 (만료 시간: 14일)
        // 키 값을 "RT:이메일" 형태로 구성하여 나중에 재발급이나 로그아웃 시 쉽게 찾을 수 있게 합니다.
        redisService.setValues("RT:" + user.getEmail(), refreshToken, java.time.Duration.ofDays(14));

        return new LoginResponse(accessToken, refreshToken);
    }
}