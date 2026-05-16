package com.finders.domain.founditem.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
        name = "found_item_buildings",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_found_item_building",
                columnNames = {"found_item_id", "building_name"}
        )
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FoundItemBuilding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "found_item_id", nullable = false)
    private FoundItem foundItem;

    @Column(name = "building_id", nullable = false, length = 50)
    private String buildingId;

    @Column(name = "building_name", nullable = false, length = 100)
    private String buildingName;

    static FoundItemBuilding of(FoundItem foundItem, String buildingId, String buildingName) {
        FoundItemBuilding association = new FoundItemBuilding();
        association.foundItem = foundItem;
        association.buildingId = buildingId;
        association.buildingName = buildingName;
        return association;
    }
}
