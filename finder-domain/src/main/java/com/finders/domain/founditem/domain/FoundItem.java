package com.finders.domain.founditem.domain;

import com.finders.common.domain.BaseTimeEntity;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.FoundStatus;
import com.finders.domain.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "found_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FoundItem extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 50)
    private String kind;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(name = "image_url", nullable = false, length = 500)
    private String imageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "found_status", nullable = false, length = 20)
    private FoundStatus foundStatus; // SEARCHING, RETURNED,

    @Enumerated(EnumType.STRING)
    @Column(name = "location_type", nullable = false, length = 20)
    private FoundLocationType locationType; // INDOOR, OUTDOOR,

    @Column(name = "building_name", length = 100)
    private String buildingName; // INDOOR인 경우 필요
    @Column(name = "floor")
    private Integer floor; // INDOOR인 경우 필요

    @Column(name = "latitude")
    private Double latitude; // OUTDOOR인 경우 필요
    @Column(name = "longitude")
    private Double longitude; // OUTDOOR인 경우 필요

    @Builder
    public FoundItem(
            User user,
            String title,
            String kind,
            String content,
            String imageUrl,
            FoundStatus foundStatus,
            FoundLocationType locationType,
            String buildingName,
            Integer floor,
            Double latitude,
            Double longitude
    ) {
        this.user = user;
        this.title = title;
        this.kind = kind;
        this.content = content;
        this.imageUrl = imageUrl;
        this.foundStatus = foundStatus;
        this.locationType = locationType;
        this.buildingName = buildingName;
        this.floor = floor;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void markReturned() {
        if (this.foundStatus != FoundStatus.SEARCHING) {
            throw new IllegalStateException("SEARCHING 상태에서만 반환 완료 처리할 수 있습니다.");
        }
        this.foundStatus = FoundStatus.RETURNED;
    }
}

