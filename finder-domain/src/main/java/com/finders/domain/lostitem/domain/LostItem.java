package com.finders.domain.lostitem.domain;

import com.finders.common.domain.BaseTimeEntity;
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
@Table(name = "lost_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LostItem extends BaseTimeEntity {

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

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_status", nullable = false, length = 20)
    private ItemStatus itemStatus;

    @OneToMany(mappedBy = "lostItem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private final List<LostItemIndoorSpot> indoorSpots = new ArrayList<>();

    @OneToMany(mappedBy = "lostItem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private final List<LostItemOutdoorPoint> outdoorPoints = new ArrayList<>();

    @Builder
    public LostItem(User user, String title, String kind, String content, String imageUrl, ItemStatus itemStatus) {
        this.user = user;
        this.title = title;
        this.kind = kind;
        this.content = content;
        this.imageUrl = imageUrl;
        this.itemStatus = itemStatus;
    }

    public void addIndoorSpot(LostItemIndoorSpot spot) {
        indoorSpots.add(spot);
        spot.assignLostItem(this);
    }

    public void addOutdoorPoint(LostItemOutdoorPoint point) {
        outdoorPoints.add(point);
        point.assignLostItem(this);
    }

    public void markReturned() {
        if (this.itemStatus != ItemStatus.SEARCHING) {
            throw new IllegalStateException("SEARCHING 상태에서만 해결 완료 처리할 수 있습니다.");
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
}
