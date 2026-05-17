package com.finders.domain.campus.service;

import com.finders.common.enums.FoundLocationType;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.lostitem.domain.LostItemIndoorSpot;
import com.finders.domain.lostitem.domain.LostItemOutdoorPoint;
import com.finders.domain.lostitem.domain.LostItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CampusLocationMatchServiceImpl implements CampusLocationMatchService {

    private static final double SAME_BUILDING_SCORE = 0.7;
    private static final double SAME_FLOOR_SCORE = 1.0;
    private static final double OUTDOOR_MAX_SCORE_DISTANCE_METERS = 50.0;

    private final CampusMapService campusMapService;

    @Override
    public double calculateIndoorMatchScore(LostItem lostItem, FoundItem foundItem) {
        if (hasSameIndoorFloor(lostItem, foundItem)) {
            return SAME_FLOOR_SCORE;
        }
        if (hasSameIndoorBuilding(lostItem, foundItem)) {
            return SAME_BUILDING_SCORE;
        }
        return 0.0;
    }

    @Override
    public double calculateOutdoorMatchScore(LostItem lostItem, FoundItem foundItem) {
        double distanceMeters = calculateLostPathToFoundPointDistanceMeters(lostItem, foundItem);
        if (Double.isInfinite(distanceMeters)) {
            return 0.0;
        }
        if (distanceMeters <= 0.0) {
            return 1.0;
        }
        return Math.max(0.0, 1.0 - (distanceMeters / OUTDOOR_MAX_SCORE_DISTANCE_METERS));
    }

    @Override
    public double calculateTotalLocationMatchScore(LostItem lostItem, FoundItem foundItem) {
        return Math.max(
                calculateIndoorMatchScore(lostItem, foundItem),
                calculateOutdoorMatchScore(lostItem, foundItem)
        );
    }

    @Override
    public boolean hasSameIndoorBuilding(LostItem lostItem, FoundItem foundItem) {
        if (!isIndoorFoundItem(foundItem)) {
            return false;
        }
        return lostItem.getIndoorSpots().stream()
                .anyMatch(spot -> Objects.equals(spot.getBuildingName(), foundItem.getBuildingName()));
    }

    @Override
    public boolean hasSameIndoorFloor(LostItem lostItem, FoundItem foundItem) {
        if (!isIndoorFoundItem(foundItem)) {
            return false;
        }
        return lostItem.getIndoorSpots().stream()
                .anyMatch(spot -> Objects.equals(spot.getBuildingName(), foundItem.getBuildingName())
                        && Objects.equals(spot.getFloor(), foundItem.getFloor()));
    }

    @Override
    public double calculateLostPathToFoundPointDistanceMeters(LostItem lostItem, FoundItem foundItem) {
        if (!isOutdoorFoundItem(foundItem) || lostItem.getOutdoorPoints().isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        List<double[]> pathPoints = lostItem.getOutdoorPoints().stream()
                .sorted(Comparator.comparingInt(LostItemOutdoorPoint::getSortOrder))
                .map(point -> new double[]{point.getLatitude(), point.getLongitude()})
                .toList();

        return campusMapService.calculateDistancePointToPathMeters(
                foundItem.getLatitude(),
                foundItem.getLongitude(),
                pathPoints
        );
    }

    @Override
    public List<FoundItem> rankFoundItemsByLocationScore(
            LostItem lostItem,
            List<FoundItem> candidates,
            int limit
    ) {
        validateLimit(limit);
        return candidates.stream()
                .filter(candidate -> calculateTotalLocationMatchScore(lostItem, candidate) > 0.0)
                .sorted((left, right) -> compareFoundItemsByScore(lostItem, left, right))
                .limit(limit)
                .toList();
    }

    @Override
    public List<LostItem> rankLostItemsByLocationScore(
            FoundItem foundItem,
            List<LostItem> candidates,
            int limit
    ) {
        validateLimit(limit);
        return candidates.stream()
                .filter(candidate -> calculateTotalLocationMatchScore(candidate, foundItem) > 0.0)
                .sorted((left, right) -> compareLostItemsByScore(foundItem, left, right))
                .limit(limit)
                .toList();
    }

    private boolean isIndoorFoundItem(FoundItem foundItem) {
        return foundItem.getLocationType() == FoundLocationType.INDOOR
                && foundItem.getBuildingName() != null
                && foundItem.getFloor() != null;
    }

    private boolean isOutdoorFoundItem(FoundItem foundItem) {
        return foundItem.getLocationType() == FoundLocationType.OUTDOOR
                && foundItem.getLatitude() != null
                && foundItem.getLongitude() != null;
    }

    private int compareFoundItemsByScore(LostItem lostItem, FoundItem left, FoundItem right) {
        int scoreComparison = Double.compare(
                calculateTotalLocationMatchScore(lostItem, right),
                calculateTotalLocationMatchScore(lostItem, left)
        );
        if (scoreComparison != 0) {
            return scoreComparison;
        }
        return compareCreatedAtDesc(left.getCreatedAt(), right.getCreatedAt());
    }

    private int compareLostItemsByScore(FoundItem foundItem, LostItem left, LostItem right) {
        int scoreComparison = Double.compare(
                calculateTotalLocationMatchScore(right, foundItem),
                calculateTotalLocationMatchScore(left, foundItem)
        );
        if (scoreComparison != 0) {
            return scoreComparison;
        }
        return compareCreatedAtDesc(left.getCreatedAt(), right.getCreatedAt());
    }

    private int compareCreatedAtDesc(LocalDateTime left, LocalDateTime right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return 1;
        }
        if (right == null) {
            return -1;
        }
        return right.compareTo(left);
    }

    private void validateLimit(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("limit은 0 이상이어야 합니다.");
        }
    }
}
