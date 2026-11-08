package com.finders.domain.push.repository;

import com.finders.domain.push.domain.PushDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

public interface PushDeviceRepository extends JpaRepository<PushDevice, Long> {

    Optional<PushDevice> findByInstallationId(String installationId);

    List<PushDevice> findAllByUser_Id(Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO push_devices (
                user_id,
                platform,
                installation_id,
                created_at,
                updated_at
            )
            VALUES (
                :userId,
                :platform,
                :installationId,
                CURRENT_TIMESTAMP,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (installation_id)
            DO UPDATE SET
                user_id = EXCLUDED.user_id,
                platform = EXCLUDED.platform,
                updated_at = clock_timestamp()
            """, nativeQuery = true)
    int upsert(
            @Param("userId") Long userId,
            @Param("platform") String platform,
            @Param("installationId") String installationId
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PushDevice device
            WHERE device.installationId = :installationId
              AND device.user.id = :userId
            """)
    int deleteOwnedDevice(
            @Param("installationId") String installationId,
            @Param("userId") Long userId
    );

    long deleteAllByUser_Id(Long userId);

    boolean existsByIdAndUser_IdAndUpdatedAt(Long id, Long userId, LocalDateTime updatedAt);

    @Modifying
    @Query("""
            DELETE FROM PushDevice device
            WHERE device.id = :id AND device.user.id = :userId
              AND device.updatedAt = :updatedAt
            """)
    int deleteUnchanged(@Param("id") Long id, @Param("userId") Long userId,
                        @Param("updatedAt") LocalDateTime updatedAt);
}
