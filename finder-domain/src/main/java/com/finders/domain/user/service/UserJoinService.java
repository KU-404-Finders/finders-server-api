package com.finders.domain.user.service;

import com.finders.common.dto.UserJoinRequest;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.redis.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserJoinService {

    private final UserRepository userRepository;
    private final RedisService redisService;
    private final PasswordEncoder passwordEncoder;

    @Transactional // 인증 실패나 저장 실패 시 모든 과정을 원자적으로 롤백
    public void join(UserJoinRequest request) {
        // 1. 인증번호 검증
        String savedCode = redisService.getValues(request.getEmail());
        if (savedCode == null || !savedCode.equals(request.getAuthCode())) {
            throw new IllegalArgumentException("인증번호가 일치하지 않거나 만료되었습니다.");
        }

        // 2. 이메일 중복 한 번 더 체크 (보안 강화)
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new IllegalStateException("이미 가입된 이메일입니다.");
        }

        // 3. 비밀번호 암호화 및 유저 저장
        // 평문이 아닌 BCrypt로 해싱하여 DB Internal 보안을 유지
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        User user = User.builder()
                .email(request.getEmail())
                .password(encodedPassword)
                .name(request.getName())
                .role(UserRole.USER)
                .build();

        userRepository.save(user);

        // 4. 가입 성공 시 Redis에서 인증번호 즉시 삭제
        redisService.deleteValues(request.getEmail());
    }
}