package com.finders.domain.campus.service;

import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItemIndoorSpot;
import com.finders.domain.lostitem.domain.LostItemOutdoorPoint;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CampusMapItemQueryServiceImpl implements CampusMapItemQueryService {

    private static final double DEFAULT_BUILDING_NEARBY_RADIUS_METERS = 50.0;

    private final FoundItemRepository foundItemRepository;
    private final LostItemRepository lostItemRepository;
    private final CampusMapService campusMapService;

    @Override
    @Transactional(readOnly = true)
    public List<FoundItem> findFoundItemsByBuilding(String buildingName) {
        campusMapService.getBuildingByName(buildingName);
        List<Long> ids = foundItemRepository.findSearchingIdsByAssociatedBuildingName(
                buildingName,
                ItemStatus.SEARCHING
        );
        if (ids.isEmpty()) {
            return List.of();
        }

        Map<Long, FoundItem> foundItemsById = foundItemRepository.findByIdInWithAssociatedBuildings(ids).stream()
                .collect(Collectors.toMap(FoundItem::getId, Function.identity()));

        List<FoundItem> result = new ArrayList<>(ids.size());
        for (Long id : ids) {
            FoundItem foundItem = foundItemsById.get(id);
            if (foundItem != null) {
                result.add(foundItem);
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LostItem> findLostItemsByBuilding(String buildingName) {
        campusMapService.getBuildingByName(buildingName);
        return lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING).stream()
                .filter(lostItem -> isLostItemRelatedToBuilding(lostItem, buildingName))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FoundItem> findFoundItemsNearCoordinate(
            double latitude,
            double longitude,
            double radiusMeters
    ) {
        validateSearchCoordinate(latitude, longitude, radiusMeters);
        return foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING).stream()
                .filter(foundItem -> isFoundItemNearCoordinate(foundItem, latitude, longitude, radiusMeters))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LostItem> findLostItemsNearCoordinate(
            double latitude,
            double longitude,
            double radiusMeters
    ) {
        validateSearchCoordinate(latitude, longitude, radiusMeters);
        return lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING).stream()
                .filter(lostItem -> isLostItemNearCoordinate(lostItem, latitude, longitude, radiusMeters))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FoundItem> findFoundItemsNearPath(
            List<double[]> pathPoints,
            double radiusMeters
    ) {
        validatePathSearch(pathPoints, radiusMeters);
        return foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING).stream()
                .filter(foundItem -> isFoundItemNearPath(foundItem, pathPoints, radiusMeters))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LostItem> findLostItemsNearPath(
            List<double[]> pathPoints,
            double radiusMeters
    ) {
        validatePathSearch(pathPoints, radiusMeters);
        return lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING).stream()
                .filter(lostItem -> isLostItemNearPath(lostItem, pathPoints, radiusMeters))
                .toList();
    }

    private boolean isLostItemRelatedToBuilding(LostItem lostItem, String buildingName) {
        boolean indoorMatch = lostItem.getIndoorSpots().stream()
                .anyMatch(spot -> buildingName.equals(spot.getBuildingName()));
        if (indoorMatch) {
            return true;
        }

        return lostItem.getOutdoorPoints().stream()
                .anyMatch(point -> campusMapService.calculateDistanceToBuildingBoundaryMeters(
                        point.getLatitude(),
                        point.getLongitude(),
                        buildingName
                ) <= DEFAULT_BUILDING_NEARBY_RADIUS_METERS);
    }

    private boolean isFoundItemNearCoordinate(
            FoundItem foundItem,
            double latitude,
            double longitude,
            double radiusMeters
    ) {
        if (foundItem.getLocationType() == FoundLocationType.OUTDOOR) {
            return foundItem.getLatitude() != null
                    && foundItem.getLongitude() != null
                    && campusMapService.calculateDistanceBetweenCoordinatesMeters(
                    latitude,
                    longitude,
                    foundItem.getLatitude(),
                    foundItem.getLongitude()
            ) <= radiusMeters;
        }

        return foundItem.getBuildingName() != null
                && campusMapService.calculateDistanceToBuildingBoundaryMeters(
                latitude,
                longitude,
                foundItem.getBuildingName()
        ) <= radiusMeters;
    }

    private boolean isLostItemNearCoordinate(
            LostItem lostItem,
            double latitude,
            double longitude,
            double radiusMeters
    ) {
        boolean outdoorMatch = lostItem.getOutdoorPoints().stream()
                .anyMatch(point -> campusMapService.calculateDistanceBetweenCoordinatesMeters(
                        latitude,
                        longitude,
                        point.getLatitude(),
                        point.getLongitude()
                ) <= radiusMeters);
        if (outdoorMatch) {
            return true;
        }

        return lostItem.getIndoorSpots().stream()
                .anyMatch(spot -> campusMapService.calculateDistanceToBuildingBoundaryMeters(
                        latitude,
                        longitude,
                        spot.getBuildingName()
                ) <= radiusMeters);
    }

    private boolean isFoundItemNearPath(FoundItem foundItem, List<double[]> pathPoints, double radiusMeters) {
        if (foundItem.getLocationType() == FoundLocationType.OUTDOOR) {
            return foundItem.getLatitude() != null
                    && foundItem.getLongitude() != null
                    && campusMapService.calculateDistancePointToPathMeters(
                    foundItem.getLatitude(),
                    foundItem.getLongitude(),
                    pathPoints
            ) <= radiusMeters;
        }

        return foundItem.getBuildingName() != null
                && hasPathPointNearBuilding(pathPoints, foundItem.getBuildingName(), radiusMeters);
    }

    private boolean isLostItemNearPath(LostItem lostItem, List<double[]> pathPoints, double radiusMeters) {
        boolean outdoorMatch = lostItem.getOutdoorPoints().stream()
                .anyMatch(point -> campusMapService.calculateDistancePointToPathMeters(
                        point.getLatitude(),
                        point.getLongitude(),
                        pathPoints
                ) <= radiusMeters);
        if (outdoorMatch) {
            return true;
        }

        return lostItem.getIndoorSpots().stream()
                .map(LostItemIndoorSpot::getBuildingName)
                .anyMatch(buildingName -> hasPathPointNearBuilding(pathPoints, buildingName, radiusMeters));
    }

    private boolean hasPathPointNearBuilding(List<double[]> pathPoints, String buildingName, double radiusMeters) {
        for (double[] pathPoint : pathPoints) {
            if (campusMapService.calculateDistanceToBuildingBoundaryMeters(
                    pathPoint[0],
                    pathPoint[1],
                    buildingName
            ) <= radiusMeters) {
                return true;
            }
        }
        return false;
    }

    private void validateSearchCoordinate(double latitude, double longitude, double radiusMeters) {
        validateRadius(radiusMeters);
        campusMapService.validateOutdoorCoordinate(latitude, longitude);
    }

    private void validatePathSearch(List<double[]> pathPoints, double radiusMeters) {
        validateRadius(radiusMeters);
        if (pathPoints == null || pathPoints.isEmpty()) {
            throw new IllegalArgumentException("경로 좌표는 최소 1개 이상 필요합니다.");
        }
        for (double[] pathPoint : pathPoints) {
            if (pathPoint == null || pathPoint.length < 2) {
                throw new IllegalArgumentException("경로 좌표는 [latitude, longitude] 형식이어야 합니다.");
            }
            campusMapService.validateOutdoorCoordinate(pathPoint[0], pathPoint[1]);
        }
    }

    private void validateRadius(double radiusMeters) {
        if (radiusMeters < 0.0) {
            throw new IllegalArgumentException("반경은 0 이상이어야 합니다.");
        }
    }
}
