package com.finders.domain.campus;

import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.domain.campus.service.CampusMapItemQueryService;
import com.finders.domain.campus.service.CampusMapItemQueryServiceImpl;
import com.finders.domain.campus.service.CampusMapServiceImpl;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class CampusMapBoundaryTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private CampusBuildingRegistry registry;
    private CampusLocationValidator validator;
    private CampusMapItemQueryService queryService;
    private List<double[]> displayedBoundary;
    private List<double[]> originalBoundary;

    @BeforeEach
    void setUp() throws IOException {
        registry = new CampusBuildingRegistry(jsonMapper);
        registry.loadCampusData();
        validator = new CampusLocationValidator(registry);
        queryService = new CampusMapItemQueryServiceImpl(
                mock(FoundItemRepository.class),
                mock(LostItemRepository.class),
                new CampusMapServiceImpl(registry, validator)
        );
        // Load the mobile outline independently of the registry's chosen validation boundary.
        displayedBoundary = readBoundary("konkuk_campus_map_boundary.json");
        originalBoundary = readBoundary("konkuk_campus_boundary.json");
    }

    static Stream<Arguments> reportedLocations() {
        return Stream.of(
                Arguments.of("산학협동관 서쪽", 37.5398, 127.0728, false),
                Arguments.of("예술문화관 남쪽 건대입구 방향", 37.5418, 127.0729, false),
                Arguments.of("대운동장 동쪽", 37.54435, 127.0793, false),
                Arguments.of("신공학관 동쪽", 37.5406, 127.0801, false),
                Arguments.of("기존 서버 거절 영역 남쪽", 37.5390, 127.0770, true),
                Arguments.of("기존 서버 거절 영역 서쪽", 37.5405, 127.0724, true),
                Arguments.of("산학협동관 더 서쪽", 37.5398, 127.0725, true),
                Arguments.of("예술문화관 남서쪽", 37.5415, 127.0725, true)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("reportedLocations")
    void displayedLocations_areAcceptedByWriteAndMapQueryValidation(
            String locationName, double latitude, double longitude, boolean previouslyRejectedByServer
    ) {
        assertThat(PolygonGeodesy.isPointInPolygon(latitude, longitude, displayedBoundary))
                .as("%s is inside the actual mobile outline", locationName).isTrue();
        assertThat(PolygonGeodesy.isPointInPolygon(latitude, longitude, originalBoundary))
                .as("%s original server result", locationName).isEqualTo(!previouslyRejectedByServer);

        assertWriteValidationAccepts(latitude, longitude);
        assertThatCode(() -> queryService.findFoundItemsNearCoordinate(latitude, longitude, 50.0))
                .doesNotThrowAnyException();
        assertThatCode(() -> queryService.findLostItemsNearCoordinate(latitude, longitude, 50.0))
                .doesNotThrowAnyException();
    }

    @Test
    void routeAcrossPreviouslyRejectedLocations_isAcceptedButOutsidePointIsRejected() {
        List<double[]> route = reportedLocations()
                .map(arguments -> new double[]{(double) arguments.get()[1], (double) arguments.get()[2]})
                .toList();
        assertThatCode(() -> queryService.findFoundItemsNearPath(route, 50.0)).doesNotThrowAnyException();
        assertThatCode(() -> queryService.findLostItemsNearPath(route, 50.0)).doesNotThrowAnyException();

        List<double[]> outsideRoute = new ArrayList<>(route);
        outsideRoute.add(new double[]{37.55, 127.075});
        assertThatThrownBy(() -> queryService.findFoundItemsNearPath(outsideRoute, 50.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> queryService.findLostItemsNearPath(outsideRoute, 50.0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyVisibleVertexAndEveryEdge_isAccepted() {
        for (int i = 0; i < displayedBoundary.size() - 1; i++) {
            double[] start = displayedBoundary.get(i);
            double[] end = displayedBoundary.get(i + 1);
            // Includes each vertex, edge midpoint, and intermediate edge positions.
            for (int step = 0; step <= 20; step++) {
                double longitude = start[0] + (end[0] - start[0]) * step / 20.0;
                double latitude = start[1] + (end[1] - start[1]) * step / 20.0;
                assertWriteValidationAccepts(latitude, longitude);
            }
        }
    }

    @Test
    void densePointsThroughoutEntireConvexDisplayedMap_areAccepted() {
        List<double[]> vertices = displayedBoundary.subList(0, displayedBoundary.size() - 1);
        double centerLongitude = vertices.stream().mapToDouble(point -> point[0]).average().orElseThrow();
        double centerLatitude = vertices.stream().mapToDouble(point -> point[1]).average().orElseThrow();
        int checked = 0;
        // A triangle fan spans the entire convex outline, including portions outside the original campus.
        for (int i = 0; i < vertices.size(); i++) {
            double[] start = vertices.get(i);
            double[] end = vertices.get((i + 1) % vertices.size());
            for (int edgeStep = 0; edgeStep < 20; edgeStep++) {
                double edgeLongitude = start[0] + (end[0] - start[0]) * edgeStep / 20.0;
                double edgeLatitude = start[1] + (end[1] - start[1]) * edgeStep / 20.0;
                for (int radialStep = 1; radialStep <= 20; radialStep++) {
                    double longitude = centerLongitude + (edgeLongitude - centerLongitude) * radialStep / 20.0;
                    double latitude = centerLatitude + (edgeLatitude - centerLatitude) * radialStep / 20.0;
                    assertThatCode(() -> validator.validateOutdoorCoordinate(latitude, longitude))
                            .as("visible map interior (%s, %s)", latitude, longitude)
                            .doesNotThrowAnyException();
                    checked++;
                }
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(6400);
    }

    @Test
    void edgeTolerance_matchesMobileMapWithoutAcceptingPointsFurtherOutside() {
        double[] southVertex = displayedBoundary.stream()
                .min(Comparator.comparingDouble(point -> point[1])).orElseThrow();
        double latitudePerMeter = 1.0 / 111_320.0;
        double nearLatitude = southVertex[1] - 0.5 * latitudePerMeter;
        double farLatitude = southVertex[1] - 2.0 * latitudePerMeter;
        assertThat(PolygonGeodesy.isPointInPolygon(nearLatitude, southVertex[0], originalBoundary)).isFalse();
        assertThat(PolygonGeodesy.isPointInPolygon(farLatitude, southVertex[0], originalBoundary)).isFalse();

        assertWriteValidationAccepts(nearLatitude, southVertex[0]);
        assertThatThrownBy(() -> validator.validateOutdoorCoordinate(farLatitude, southVertex[0]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void previouslySavedLocationOutsideDisplayedMap_remainsValidForEditing() {
        double latitude = 37.5444;
        double longitude = 127.0731;
        assertThat(PolygonGeodesy.isPointInPolygon(latitude, longitude, originalBoundary)).isTrue();
        assertThat(PolygonGeodesy.distanceToPolygonBoundaryMeters(latitude, longitude, displayedBoundary))
                .isGreaterThan(0.8);
        assertWriteValidationAccepts(latitude, longitude);
    }

    @ParameterizedTest
    @CsvSource({"37.55, 127.075", "37.54, 127.071", "37.54, 127.084", "37.537, 127.077"})
    void locationsOutsideBothBoundaries_areRejected(double latitude, double longitude) {
        assertThat(registry.isInsideCampus(latitude, longitude)).isFalse();
        assertThatThrownBy(() -> validator.validateOutdoorCoordinate(latitude, longitude))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate(outdoorLocation(latitude, longitude)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> queryService.findFoundItemsNearCoordinate(latitude, longitude, 50.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> queryService.findLostItemsNearCoordinate(latitude, longitude, 50.0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void assertWriteValidationAccepts(double latitude, double longitude) {
        assertThat(registry.isInsideCampus(latitude, longitude)).isTrue();
        // Lost item create/update validate each outdoor point here; found item writes use validate(location).
        assertThatCode(() -> validator.validateOutdoorCoordinate(latitude, longitude)).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(outdoorLocation(latitude, longitude))).doesNotThrowAnyException();
    }

    private FoundItemLocationRequest outdoorLocation(double latitude, double longitude) {
        return jsonMapper.convertValue(Map.of(
                "type", "OUTDOOR", "latitude", latitude, "longitude", longitude
        ), FoundItemLocationRequest.class);
    }

    private List<double[]> readBoundary(String name) throws IOException {
        try (InputStream input = new ClassPathResource("campus/" + name).getInputStream()) {
            return jsonMapper.convertValue(
                    jsonMapper.readTree(input).get("features").get(0).get("geometry").get("coordinates").get(0),
                    jsonMapper.getTypeFactory().constructCollectionType(List.class, double[].class)
            );
        }
    }
}
