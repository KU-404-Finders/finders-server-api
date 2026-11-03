package com.finders.domain.push.domain;

import com.finders.common.domain.BaseTimeEntity;
import com.finders.domain.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
        name = "push_devices",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_push_devices_installation_id",
                columnNames = "installation_id"
        ),
        indexes = @Index(
                name = "idx_push_devices_user_id",
                columnList = "user_id"
        )
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PushDevice extends BaseTimeEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "user_id", nullable = false)
        private User user;

        @Enumerated(EnumType.STRING)
        @Column(nullable = false, length = 20)
        private PushPlatform platform;

        @Column(name = "installation_id", nullable = false, length = 255)
        private String installationId;

        public PushDevice(
                User user,
                PushPlatform platform,
                String installationId
        ) {
                this.user = user;
                this.platform = platform;
                this.installationId = installationId;
        }

        public void reconnect(User user, PushPlatform platform) {
                this.user = user;
                this.platform = platform;
        }
}
