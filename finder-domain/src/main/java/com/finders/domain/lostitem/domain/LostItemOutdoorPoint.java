package com.finders.domain.lostitem.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "lost_item_outdoor_points")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LostItemOutdoorPoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lost_item_id", nullable = false)
    private LostItem lostItem;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Builder
    public LostItemOutdoorPoint(double latitude, double longitude, int sortOrder) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.sortOrder = sortOrder;
    }

    void assignLostItem(LostItem lostItem) {
        this.lostItem = lostItem;
    }
}
