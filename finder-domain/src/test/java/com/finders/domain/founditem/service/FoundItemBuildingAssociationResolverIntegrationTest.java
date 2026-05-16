package com.finders.domain.founditem.service;

import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FoundItemBuildingAssociationResolverIntegrationTest {

    private FoundItemBuildingAssociationResolver resolver;

    @BeforeEach
    void setUp() throws IOException {
        CampusBuildingRegistry registry = new CampusBuildingRegistry();
        registry.loadCampusData();
        resolver = new FoundItemBuildingAssociationResolver(registry);
    }

    @Test
    void resolveIndoor_returnsSelectedBuilding() throws IOException {
        List<CampusBuilding> result = resolver.resolveIndoor("행정관");
        assertThat(result).extracting(CampusBuilding::getName).containsExactly("행정관");
    }

    @Test
    void resolveOutdoor_nearBuilding_includesBuildingWithinRadius() {
        // 행정관 폴리곤 서쪽 야외 (캠퍼스 내)
        List<CampusBuilding> result = resolver.resolveOutdoor(37.54290, 127.07510);

        assertThat(result).extracting(CampusBuilding::getName).contains("행정관");
    }

    @Test
    void resolveOutdoor_farFromAllBuildings_returnsSingleNearestBuilding() {
        // 캠퍼스 중심부 공터에 가까운 좌표 (반경 50m 내 건물이 없을 수 있음)
        List<CampusBuilding> result = resolver.resolveOutdoor(37.54420, 127.07650);

        assertThat(result).hasSize(1);
    }
}
