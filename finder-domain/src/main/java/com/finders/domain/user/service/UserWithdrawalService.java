package com.finders.domain.user.service;

import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

    private final UserRepository userRepository;
    private final org.springframework.context.ApplicationEventPublisher events;

    @Transactional
    public void withdraw(String authenticatedEmail) {
        if (userRepository.findByEmail(authenticatedEmail).isEmpty()) {
            throw new IllegalArgumentException("존재하지 않는 사용자입니다.");
        }

        userRepository.deleteByEmail(authenticatedEmail);
        events.publishEvent(new com.finders.domain.chat.ChatSubscriptionRevoked(authenticatedEmail, null));
    }
}
