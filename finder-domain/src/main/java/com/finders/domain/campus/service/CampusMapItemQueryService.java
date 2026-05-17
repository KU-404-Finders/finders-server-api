package com.finders.domain.campus.service;

import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.lostitem.domain.LostItem;

import java.util.List;

public interface CampusMapItemQueryService {

    /**
     * 지도에서 선택한 건물과 관련된 습득물 목록을 조회합니다.
     */
    List<FoundItem> findFoundItemsByBuilding(String buildingName);

    /**
     * 지도에서 선택한 건물과 관련된 분실물 목록을 조회합니다.
     */
    List<LostItem> findLostItemsByBuilding(String buildingName);

    /**
     * 특정 좌표 주변 반경 안에 있는 습득물 목록을 조회합니다.
     */
    List<FoundItem> findFoundItemsNearCoordinate(
            double latitude,
            double longitude,
            double radiusMeters
    );

    /**
     * 특정 좌표 주변 반경 안에 있는 분실물 목록을 조회합니다.
     */
    List<LostItem> findLostItemsNearCoordinate(
            double latitude,
            double longitude,
            double radiusMeters
    );

    /**
     * 분실 경로 또는 사용자가 선택한 경로 주변에 있는 습득물 목록을 조회합니다.
     */
    List<FoundItem> findFoundItemsNearPath(
            List<double[]> pathPoints,
            double radiusMeters
    );

    /**
     * 경로 주변 반경 안에 있는 분실물 목록을 조회합니다.
     */
    List<LostItem> findLostItemsNearPath(
            List<double[]> pathPoints,
            double radiusMeters
    );
}
