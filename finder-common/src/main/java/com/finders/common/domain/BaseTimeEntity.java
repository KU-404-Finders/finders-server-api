package com.finders.common.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class) // [Why] JPA Auditing 기능을 이 클래스에 매핑합니다.
public abstract class BaseTimeEntity {

    @CreatedDate // [How] 엔티티가 생성되어 저장될 때 시간이 자동 저장됩니다.
    @Column(updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate // [How] 엔티티의 값이 변경될 때 시간이 자동 업데이트됩니다.
    @Column(nullable = false)
    private LocalDateTime updatedAt;
}