package com.finders.domain.campus.service;

import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.lostitem.domain.LostItem;

import java.util.List;

public interface CampusLocationMatchService {

    /**
     * 분실물의 실내 후보 위치와 습득물의 실내 위치가 얼마나 유사한지 점수로 계산합니다.
     */
    double calculateIndoorMatchScore(LostItem lostItem, FoundItem foundItem);

    /**
     * 분실물의 실외 경로와 습득물의 실외 좌표가 얼마나 가까운지 점수로 계산합니다.
     */
    double calculateOutdoorMatchScore(LostItem lostItem, FoundItem foundItem);

    /**
     * 실내 점수와 실외 점수를 조합하여 최종 위치 유사도 점수를 계산합니다.
     */
    double calculateTotalLocationMatchScore(LostItem lostItem, FoundItem foundItem);

    /**
     * 분실물의 실내 후보 중 습득물과 같은 건물이 있는지 확인합니다.
     */
    boolean hasSameIndoorBuilding(LostItem lostItem, FoundItem foundItem);

    /**
     * 분실물의 실내 후보 중 습득물과 같은 건물 및 같은 층이 있는지 확인합니다.
     */
    boolean hasSameIndoorFloor(LostItem lostItem, FoundItem foundItem);

    /**
     * 분실물의 실외 경로와 습득물의 실외 좌표 사이의 최단 거리를 미터 단위로 계산합니다.
     */
    double calculateLostPathToFoundPointDistanceMeters(LostItem lostItem, FoundItem foundItem);

    /**
     * 특정 분실물과 후보 습득물 목록을 위치 유사도 높은 순서로 정렬하고 최대 개수만 반환합니다.
     */
    List<FoundItem> rankFoundItemsByLocationScore(
            LostItem lostItem,
            List<FoundItem> candidates,
            int limit
    );

    /**
     * 특정 습득물과 후보 분실물 목록을 위치 유사도 높은 순서로 정렬하고 최대 개수만 반환합니다.
     */
    List<LostItem> rankLostItemsByLocationScore(
            FoundItem foundItem,
            List<LostItem> candidates,
            int limit
    );
}
