package com.finders.domain.push.service;

import com.finders.domain.push.domain.PushPlatform;
import com.finders.domain.push.repository.PushDeviceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PushTargets {
    private final PushDeviceRepository devices;

    public record Target(Long id, Long userId, String installationId, LocalDateTime updatedAt,
                         PushPlatform platform) {}

    @Transactional(readOnly = true)
    public List<Target> forUser(Long userId) {
        return devices.findAllByUser_Id(userId).stream()
                .map(device -> new Target(device.getId(), userId,
                        device.getInstallationId(), device.getUpdatedAt(), device.getPlatform()))
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isCurrent(Target target) {
        return devices.existsByIdAndUser_IdAndUpdatedAt(target.id(), target.userId(), target.updatedAt());
    }

    @Transactional
    public void removeUnregistered(Target target) {
        // An old failure must not delete a device re-registered while FCM was in flight.
        devices.deleteUnchanged(target.id(), target.userId(), target.updatedAt());
    }
}
