package com.finders.domain.push.service;

import com.finders.domain.push.domain.PushPlatform;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PushDeviceService {

    private final PushDeviceRepository pushDeviceRepository;
    private final UserRepository userRepository;

    @Transactional
    public void register(
            String userEmail,
            PushPlatform platform,
            String installationId
    ) {
        validateInstallationId(installationId);

        if (platform == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "기기 플랫폼은 필수입니다."
            );
        }

        User user = requireUser(userEmail);

        pushDeviceRepository.upsert(
                user.getId(),
                platform.name(),
                installationId
        );
    }

    @Transactional
    public void unregister(
            String userEmail,
            String installationId
    ) {
        validateInstallationId(installationId);

        User user = requireUser(userEmail);

        pushDeviceRepository.deleteOwnedDevice(
                installationId,
                user.getId()
        );
    }

    private User requireUser(String userEmail) {
        return userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "존재하지 않는 사용자입니다."
                ));
    }

    private void validateInstallationId(String installationId) {
        if (installationId == null
                || installationId.isBlank()
                || installationId.length() > 255) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "설치 식별자는 공백이 아닌 255자 이하여야 합니다."
            );
        }
    }
}
