package com.finders.domain.campus.service;

import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.campus.PolygonGeodesy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CampusMapServiceImpl implements CampusMapService {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private final CampusBuildingRegistry campusBuildingRegistry;
    private final CampusLocationValidator campusLocationValidator;

    @Override
    public List<CampusBuilding> getAllBuildings() {
        return List.copyOf(campusBuildingRegistry.getAllBuildings());
    }

    @Override
    public Optional<CampusBuilding> findBuildingByName(String buildingName) {
        return campusBuildingRegistry.findByName(buildingName);
    }

    @Override
    public CampusBuilding getBuildingByName(String buildingName) {
        return campusBuildingRegistry.requireByName(buildingName);
    }

    @Override
    public List<double[]> getCampusBoundary() {
        return campusBuildingRegistry.getCampusBoundaryRing();
    }

    @Override
    public List<double[]> getBuildingBoundary(String buildingName) {
        return getBuildingByName(buildingName).getBoundaryRing();
    }

    @Override
    public boolean isInsideCampus(double latitude, double longitude) {
        return campusBuildingRegistry.isInsideCampus(latitude, longitude);
    }

    @Override
    public boolean isInsideBuilding(double latitude, double longitude, String buildingName) {
        return PolygonGeodesy.isPointInPolygon(
                latitude,
                longitude,
                getBuildingBoundary(buildingName)
        );
    }

    @Override
    public Optional<CampusBuilding> findContainingBuilding(double latitude, double longitude) {
        return campusBuildingRegistry.getAllBuildings().stream()
                .filter(building -> PolygonGeodesy.isPointInPolygon(latitude, longitude, building.getBoundaryRing()))
                .findFirst();
    }

    @Override
    public List<CampusBuilding> findNearbyBuildings(double latitude, double longitude, double radiusMeters) {
        validateRadius(radiusMeters);
        return campusBuildingRegistry.getAllBuildings().stream()
                .filter(building -> building.distanceToBoundaryMeters(latitude, longitude) <= radiusMeters)
                .sorted(Comparator.comparingDouble(building -> building.distanceToBoundaryMeters(latitude, longitude)))
                .toList();
    }

    @Override
    public CampusBuilding findNearestBuilding(double latitude, double longitude) {
        return campusBuildingRegistry.getAllBuildings().stream()
                .min(Comparator.comparingDouble(building -> building.distanceToBoundaryMeters(latitude, longitude)))
                .orElseThrow(() -> new IllegalStateException("캠퍼스 건물 데이터가 비어 있습니다."));
    }

    @Override
    public double calculateDistanceToBuildingBoundaryMeters(
            double latitude,
            double longitude,
            String buildingName
    ) {
        return getBuildingByName(buildingName).distanceToBoundaryMeters(latitude, longitude);
    }

    @Override
    public double calculateDistanceBetweenCoordinatesMeters(
            double sourceLatitude,
            double sourceLongitude,
            double targetLatitude,
            double targetLongitude
    ) {
        double sourceLatRad = Math.toRadians(sourceLatitude);
        double targetLatRad = Math.toRadians(targetLatitude);
        double deltaLatRad = Math.toRadians(targetLatitude - sourceLatitude);
        double deltaLonRad = Math.toRadians(targetLongitude - sourceLongitude);

        double haversine = Math.sin(deltaLatRad / 2.0) * Math.sin(deltaLatRad / 2.0)
                + Math.cos(sourceLatRad) * Math.cos(targetLatRad)
                * Math.sin(deltaLonRad / 2.0) * Math.sin(deltaLonRad / 2.0);
        double centralAngle = 2.0 * Math.atan2(Math.sqrt(haversine), Math.sqrt(1.0 - haversine));
        return EARTH_RADIUS_METERS * centralAngle;
    }

    @Override
    public double calculateDistancePointToPathMeters(
            double latitude,
            double longitude,
            List<double[]> pathPoints
    ) {
        if (pathPoints == null || pathPoints.isEmpty()) {
            throw new IllegalArgumentException("경로 좌표는 최소 1개 이상 필요합니다.");
        }
        if (pathPoints.size() == 1) {
            double[] point = requirePathPoint(pathPoints.get(0));
            return calculateDistanceBetweenCoordinatesMeters(latitude, longitude, point[0], point[1]);
        }

        double minDistance = Double.MAX_VALUE;
        for (int i = 0; i < pathPoints.size() - 1; i++) {
            double[] start = requirePathPoint(pathPoints.get(i));
            double[] end = requirePathPoint(pathPoints.get(i + 1));
            double distance = PolygonGeodesy.distancePointToSegmentMeters(
                    latitude,
                    longitude,
                    start[0],
                    start[1],
                    end[0],
                    end[1]
            );
            minDistance = Math.min(minDistance, distance);
        }
        return minDistance;
    }

    @Override
    public void validateIndoorSpot(String buildingName, Integer floor) {
        campusLocationValidator.validateIndoorSpot(buildingName, floor);
    }

    @Override
    public void validateOutdoorCoordinate(double latitude, double longitude) {
        campusLocationValidator.validateOutdoorCoordinate(latitude, longitude);
    }

    private void validateRadius(double radiusMeters) {
        if (radiusMeters < 0.0) {
            throw new IllegalArgumentException("반경은 0 이상이어야 합니다.");
        }
    }

    private double[] requirePathPoint(double[] point) {
        if (point == null || point.length < 2) {
            throw new IllegalArgumentException("경로 좌표는 [latitude, longitude] 형식이어야 합니다.");
        }
        return point;
    }
}
