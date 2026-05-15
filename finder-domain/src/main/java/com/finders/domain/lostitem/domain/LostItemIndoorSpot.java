package com.finders.domain.lostitem.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "lost_item_indoor_spots")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LostItemIndoorSpot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lost_item_id", nullable = false)
    private LostItem lostItem;

    @Column(name = "building_name", nullable = false, length = 100)
    private String buildingName;

    @Column(nullable = false)
    private Integer floor;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Builder
    public LostItemIndoorSpot(String buildingName, Integer floor, int sortOrder) {
        this.buildingName = buildingName;
        this.floor = floor;
        this.sortOrder = sortOrder;
    }

    void assignLostItem(LostItem lostItem) {
        this.lostItem = lostItem;
    }
}
