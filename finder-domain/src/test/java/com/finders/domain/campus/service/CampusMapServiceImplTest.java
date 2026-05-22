package com.finders.domain.campus.service;

import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import com.finders.domain.campus.CampusLocationValidator;
import org.junit.jupiter.api.BeforeEach;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CampusMapServiceImplTest {

    private CampusMapService campusMapService;

    @BeforeEach
    void setUp() throws IOException {
        CampusBuildingRegistry registry = new CampusBuildingRegistry(JsonMapper.builder().build());
        registry.loadCampusData();

        CampusLocationValidator validator = new CampusLocationValidator(registry);
        campusMapService = new CampusMapServiceImpl(registry, validator);
    }

    @Test
    void getAllBuildings_returnsCampusBuildings() {
        List<CampusBuilding> buildings = campusMapService.getAllBuildings();

        assertThat(buildings).isNotEmpty();
        assertThat(buildings)
                .extracting(CampusBuilding::getId)
                .contains(1);
        assertThat(buildings)
                .extracting(CampusBuilding::getName)
                .contains("행정관");
    }

    @Test
    void isInsideCampus_returnsTrueForCampusCoordinate() {
        boolean inside = campusMapService.isInsideCampus(37.5428785, 127.0752507);

        assertThat(inside).isTrue();
    }

    @Test
    void findNearestBuilding_returnsNearestCampusBuilding() {
        CampusBuilding nearest = campusMapService.findNearestBuilding(37.54290, 127.07510);

        assertThat(nearest).isNotNull();
        assertThat(nearest.getName()).isNotBlank();
        System.out.println("nearest building = " + nearest.getName());
    }

    @Test
    void calculateDistanceToBuildingBoundaryMeters_returnsNonNegativeDistance() {
        double distance = campusMapService.calculateDistanceToBuildingBoundaryMeters(
                37.540953, 127.079598,
                "신공학관"
        );

        assertThat(distance).isGreaterThanOrEqualTo(0.0);
        System.out.println("distance to boundary(m) = " + distance);
    }

    @Test
    void calculateDistanceBetweenCoordinatesMeters_returnsDistanceInMeters() {
        double distance = campusMapService.calculateDistanceBetweenCoordinatesMeters(
                37.54280,
                127.07500,
                37.54300,
                127.07530
        );

        assertThat(distance).isGreaterThan(0.0);
        System.out.println("coordinate distance(m) = " + distance);
    }

    @Test
    void calculateDistancePointToPathMeters_returnsShortestDistanceToPath() {
        List<double[]> path = List.of(
                new double[]{37.54280, 127.07500},
                new double[]{37.54300, 127.07530},
                new double[]{37.54320, 127.07560}
        );

        double distance = campusMapService.calculateDistancePointToPathMeters(
                37.54290,
                127.07510,
                path
        );

        assertThat(distance).isGreaterThanOrEqualTo(0.0);
        System.out.println("distance to path(m) = " + distance);
    }

    @Test
    void findNearbyBuildings_returnsBuildingsWithinRadius() {
        List<CampusBuilding> nearbyBuildings = campusMapService.findNearbyBuildings(
                37.542259, 127.079257,
                50.0
        );

        assertThat(nearbyBuildings).isNotEmpty();
        System.out.println("nearby buildings = " + nearbyBuildings.stream()
                .map(CampusBuilding::getName)
                .toList());
    }
}
