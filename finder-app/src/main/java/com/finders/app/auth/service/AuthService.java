package com.finders.app.auth.service;

import com.finders.app.auth.jwt.JwtProvider;
import com.finders.common.dto.LoginRequest;
import com.finders.common.dto.LoginResponse;
import com.finders.common.dto.ReissueRequest;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.redis.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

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
        requireActive(user);

        // 3. Tokens 발급
        String accessToken = jwtProvider.createAccessToken(user.getEmail());
        String refreshToken = jwtProvider.createRefreshToken(user.getEmail());

        // 4. Refresh Token을 Redis에 저장 (만료 시간: 14일)
        // 키 값을 "RT:이메일" 형태로 구성하여 나중에 재발급이나 로그아웃 시 쉽게 찾을 수 있게 합니다.
        redisService.setValues("RT:" + user.getEmail(), refreshToken, Duration.ofDays(14));

        return new LoginResponse(accessToken, refreshToken, user.getId(), user.getRole().name(),
                user.getRole() == com.finders.domain.user.domain.UserRole.ADMIN);
    }

    @Transactional
    public LoginResponse reissue(ReissueRequest request) {
        String refreshToken = request.refreshToken();

        if (!jwtProvider.validateToken(refreshToken)) {
            throw new IllegalArgumentException("유효하지 않은 리프레시 토큰입니다.");
        }

        if (!jwtProvider.isRefreshToken(refreshToken)) {
            throw new IllegalArgumentException("리프레시 토큰만 재발급에 사용할 수 있습니다.");
        }

        String email = jwtProvider.getEmailFromToken(refreshToken);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 회원입니다."));
        requireActive(user);
        String redisKey = "RT:" + email;
        String savedRefreshToken = redisService.getValues(redisKey);

        if (savedRefreshToken == null || !savedRefreshToken.equals(refreshToken)) {
            throw new IllegalArgumentException("리프레시 토큰이 만료되었거나 유효하지 않습니다.");
        }

        String newAccessToken = jwtProvider.createAccessToken(email);
        String newRefreshToken = jwtProvider.createRefreshToken(email);

        // 비밀번호 재설정/로그아웃이 토큰을 삭제한 뒤 재발급이 되살리는 경합을 방지한다.
        if (!redisService.replaceIfMatches(redisKey, refreshToken, newRefreshToken, Duration.ofDays(14))) {
            throw new IllegalArgumentException("리프레시 토큰이 만료되었거나 유효하지 않습니다.");
        }

        return new LoginResponse(newAccessToken, newRefreshToken, user.getId(), user.getRole().name(),
                user.getRole() == com.finders.domain.user.domain.UserRole.ADMIN);
    }

    private void requireActive(User user) {
        if (user.isSuspended()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "이용이 제한된 계정입니다.");
    }

    public void logout(String email) {
        redisService.deleteValues("RT:" + email);
    }
}
