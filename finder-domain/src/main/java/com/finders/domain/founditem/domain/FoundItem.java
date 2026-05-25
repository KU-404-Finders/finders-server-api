package com.finders.domain.founditem.domain;

import com.finders.common.domain.BaseTimeEntity;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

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
    @Column(name = "item_status", nullable = false, length = 20)
    private ItemStatus itemStatus;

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

    @OneToMany(mappedBy = "foundItem", cascade = CascadeType.ALL, orphanRemoval = true)
    private final List<FoundItemBuilding> associatedBuildings = new ArrayList<>();

    @Builder
    public FoundItem(
            User user,
            String title,
            String kind,
            String content,
            String imageUrl,
            ItemStatus itemStatus,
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
        this.itemStatus = itemStatus;
        this.locationType = locationType;
        this.buildingName = buildingName;
        this.floor = floor;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void markReturned() {
        if (this.itemStatus != ItemStatus.SEARCHING) {
            throw new IllegalStateException("SEARCHING 상태에서만 반환 완료 처리할 수 있습니다.");
        }
        this.itemStatus = ItemStatus.RETURNED;
    }

    public void updateDetails(String title, String kind, String content) {
        this.title = title;
        this.kind = kind;
        this.content = content;
    }

    public void updateImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public void updateLocation(
            FoundLocationType locationType,
            String buildingName,
            Integer floor,
            Double latitude,
            Double longitude
    ) {
        this.locationType = locationType;
        if (locationType == FoundLocationType.INDOOR) {
            this.buildingName = buildingName;
            this.floor = floor;
            this.latitude = null;
            this.longitude = null;
        } else {
            this.buildingName = null;
            this.floor = null;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public void clearAssociatedBuildings() {
        associatedBuildings.clear();
    }

    public void addAssociatedBuilding(int buildingId, String buildingName) {
        associatedBuildings.add(FoundItemBuilding.of(this, buildingId, buildingName));
    }

    public List<String> getAssociatedBuildingNames() {
        return associatedBuildings.stream()
                .map(FoundItemBuilding::getBuildingName)
                .toList();
    }
}
