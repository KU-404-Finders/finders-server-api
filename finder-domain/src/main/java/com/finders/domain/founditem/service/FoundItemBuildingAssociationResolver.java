package com.finders.domain.founditem.service;

import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Component
@RequiredArgsConstructor
public class FoundItemBuildingAssociationResolver {

    public static final double NEARBY_RADIUS_METERS = 50.0;

    private final CampusBuildingRegistry campusBuildingRegistry;

    public List<CampusBuilding> resolveIndoor(String buildingName) {
        return List.of(campusBuildingRegistry.requireByName(buildingName));
    }

    /**
     * OUTDOOR: 폴리곤 경계까지 50m 이내 건물 전부. 없으면 경계 거리가 가장 가까운 건물 1개.
     */
    public List<CampusBuilding> resolveOutdoor(double latitude, double longitude) {
        List<BuildingDistance> distances = new ArrayList<>();
        for (CampusBuilding building : campusBuildingRegistry.getAllBuildings()) {
            double distanceMeters = building.distanceToBoundaryMeters(latitude, longitude);
            distances.add(new BuildingDistance(building, distanceMeters));
        }

        List<CampusBuilding> withinRadius = distances.stream()
                .filter(entry -> entry.distanceMeters() <= NEARBY_RADIUS_METERS)
                .sorted(Comparator.comparingDouble(BuildingDistance::distanceMeters))
                .map(BuildingDistance::building)
                .toList();

        if (!withinRadius.isEmpty()) {
            return withinRadius;
        }

        return distances.stream()
                .min(Comparator.comparingDouble(BuildingDistance::distanceMeters))
                .map(entry -> List.of(entry.building()))
                .orElseThrow(() -> new IllegalStateException("캠퍼스 건물 데이터가 비어 있습니다."));
    }

    private record BuildingDistance(CampusBuilding building, double distanceMeters) {
    }
}
