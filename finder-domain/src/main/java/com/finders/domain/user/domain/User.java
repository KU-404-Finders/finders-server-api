package com.finders.domain.user.domain;

import com.finders.common.domain.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true) // 중복 가입 방지
    private String email;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean suspended;
    @Column(name = "suspension_reason", length = 1000)
    private String suspensionReason;
    @Column(name = "suspended_at")
    private java.time.Instant suspendedAt;

    public void setSuspension(boolean suspended, String reason) {
        this.suspended = suspended;
        this.suspensionReason = suspended ? reason : null;
        this.suspendedAt = suspended ? java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS) : null;
    }

    @Builder
    public User(String email, String password, String name, UserRole role) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.role = role;
    }

    public void changePassword(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            throw new IllegalArgumentException("암호화된 비밀번호는 비어 있을 수 없습니다.");
        }

        this.password = encodedPassword;
    }
}
