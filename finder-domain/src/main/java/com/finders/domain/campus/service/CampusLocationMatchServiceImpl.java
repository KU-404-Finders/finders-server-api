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
                .map(candidate -> new ScoredFoundItem(
                        candidate,
                        calculateTotalLocationMatchScore(lostItem, candidate)
                ))
                .filter(candidate -> candidate.locationScore() > 0.0)
                .sorted(this::compareScoredFoundItems)
                .limit(limit)
                .map(ScoredFoundItem::foundItem)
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
                .map(candidate -> new ScoredLostItem(
                        candidate,
                        calculateTotalLocationMatchScore(candidate, foundItem)
                ))
                .filter(candidate -> candidate.locationScore() > 0.0)
                .sorted(this::compareScoredLostItems)
                .limit(limit)
                .map(ScoredLostItem::lostItem)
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

    private int compareScoredFoundItems(ScoredFoundItem left, ScoredFoundItem right) {
        int scoreComparison = Double.compare(right.locationScore(), left.locationScore());
        if (scoreComparison != 0) {
            return scoreComparison;
        }
        return compareCreatedAtDesc(left.foundItem().getCreatedAt(), right.foundItem().getCreatedAt());
    }

    private int compareScoredLostItems(ScoredLostItem left, ScoredLostItem right) {
        int scoreComparison = Double.compare(right.locationScore(), left.locationScore());
        if (scoreComparison != 0) {
            return scoreComparison;
        }
        return compareCreatedAtDesc(left.lostItem().getCreatedAt(), right.lostItem().getCreatedAt());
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

    private record ScoredFoundItem(FoundItem foundItem, double locationScore) {
    }

    private record ScoredLostItem(LostItem lostItem, double locationScore) {
    }
}
