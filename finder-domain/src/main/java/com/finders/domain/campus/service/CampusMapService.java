package com.finders.domain.campus.service;

import com.finders.domain.campus.CampusBuilding;

import java.util.List;
import java.util.Optional;

public interface CampusMapService {

    /**
     * 캠퍼스 지도에 표시할 전체 건물 목록을 조회합니다.
     */
    List<CampusBuilding> getAllBuildings();

    /**
     * 건물명으로 건물을 조회합니다. 존재하지 않으면 빈 Optional을 반환합니다.
     */
    Optional<CampusBuilding> findBuildingByName(String buildingName);

    /**
     * 건물명으로 건물을 조회합니다. 존재하지 않으면 예외를 발생시키는 용도로 사용합니다.
     */
    CampusBuilding getBuildingByName(String buildingName);

    /**
     * 캠퍼스 전체 경계 폴리곤 좌표를 반환합니다.
     */
    List<double[]> getCampusBoundary();

    /**
     * 특정 건물의 외곽 폴리곤 좌표를 반환합니다.
     */
    List<double[]> getBuildingBoundary(String buildingName);

    /**
     * 입력 좌표가 캠퍼스 전체 경계 안에 있는지 확인합니다.
     */
    boolean isInsideCampus(double latitude, double longitude);

    /**
     * 입력 좌표가 특정 건물 폴리곤 내부에 있는지 확인합니다.
     */
    boolean isInsideBuilding(double latitude, double longitude, String buildingName);

    /**
     * 입력 좌표를 포함하는 건물을 찾습니다. 건물 내부가 아니면 빈 Optional을 반환합니다.
     */
    Optional<CampusBuilding> findContainingBuilding(double latitude, double longitude);

    /**
     * 입력 좌표 주변의 건물 목록을 반경 기준으로 조회합니다.
     */
    List<CampusBuilding> findNearbyBuildings(double latitude, double longitude, double radiusMeters);

    /**
     * 입력 좌표에서 가장 가까운 건물을 조회합니다.
     */
    CampusBuilding findNearestBuilding(double latitude, double longitude);

    /**
     * 입력 좌표에서 특정 건물 외곽선까지의 최단 거리를 미터 단위로 계산합니다.
     */
    double calculateDistanceToBuildingBoundaryMeters(
            double latitude,
            double longitude,
            String buildingName
    );

    /**
     * 두 위도/경도 좌표 사이의 거리를 미터 단위로 계산합니다.
     */
    double calculateDistanceBetweenCoordinatesMeters(
            double sourceLatitude,
            double sourceLongitude,
            double targetLatitude,
            double targetLongitude
    );

    /**
     * 입력 좌표에서 경로를 구성하는 여러 좌표 선분까지의 최단 거리를 미터 단위로 계산합니다.
     * pathPoints의 각 좌표는 [latitude, longitude] 순서로 전달합니다.
     */
    double calculateDistancePointToPathMeters(
            double latitude,
            double longitude,
            List<double[]> pathPoints
    );

    /**
     * 건물명과 층수가 캠퍼스 건물 데이터 기준으로 유효한지 검증합니다.
     */
    void validateIndoorSpot(String buildingName, Integer floor);

    /**
     * 실외 좌표가 캠퍼스 경계 안에 있는지 검증합니다.
     */
    void validateOutdoorCoordinate(double latitude, double longitude);
}
