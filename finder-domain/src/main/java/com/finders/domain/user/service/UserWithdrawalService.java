package com.finders.domain.user.service;

import com.finders.domain.chat.ChatSubscriptionRevoked;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

    private final UserRepository userRepository;
    private final PushDeviceRepository pushDeviceRepository;
    private final ApplicationEventPublisher events;

    @Transactional
    public void withdraw(String authenticatedEmail) {
        User user = userRepository.findByEmail(authenticatedEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("존재하지 않는 사용자입니다.")
                );

        pushDeviceRepository.deleteAllByUser_Id(user.getId());
        pushDeviceRepository.flush();

        userRepository.deleteByEmail(authenticatedEmail);

        events.publishEvent(
                new ChatSubscriptionRevoked(authenticatedEmail, null)
        );
    }
}
