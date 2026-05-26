package com.finders.domain.user.service;

import com.finders.common.dto.user.UserMeResponse;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public UserMeResponse getMyInfo(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        return UserMeResponse.builder()
                .email(user.getEmail())
                .name(user.getName())
                .build();
    }
}
