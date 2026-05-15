package com.finders.domain.campus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.enums.FoundLocationType;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class CampusLocationValidator {

    private static final String BUILDINGS_RESOURCE = "campus/konkuk_buildings_full_coordinates.json";
    private static final String BOUNDARY_RESOURCE = "campus/konkuk_campus_boundary.json";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final Map<String, BuildingInfo> buildingsByName = new HashMap<>();
    private List<double[]> campusBoundaryRing;

    @PostConstruct
    void loadCampusData() throws IOException {
        loadBuildings();
        loadCampusBoundary();
    }

    public void validate(FoundItemLocationRequest location) {
        if (location.getType() == FoundLocationType.INDOOR) {
            validateIndoorSpot(location.getBuildingName(), location.getFloor());
            return;
        }
        validateOutdoorCoordinate(location.getLatitude(), location.getLongitude());
    }

    /** 건물명·층수가 캠퍼스 데이터와 일치하는지 검증합니다. (분실·습득 공통) */
    public void validateIndoorSpot(String buildingName, Integer floor) {
        if (buildingName == null || buildingName.isBlank()) {
            throw new IllegalArgumentException("건물명은 필수입니다.");
        }
        if (floor == null) {
            throw new IllegalArgumentException("층수는 필수입니다.");
        }
        if (floor == 0) {
            throw new IllegalArgumentException("층수는 0일 수 없습니다.");
        }

        BuildingInfo building = buildingsByName.get(buildingName);
        if (building == null) {
            throw new IllegalArgumentException("등록되지 않은 건물명입니다: " + buildingName);
        }

        if (!building.isValidFloor(floor)) {
            throw new IllegalArgumentException(
                    "해당 건물에서 허용되지 않는 층수입니다. (허용: " + building.describeAllowedFloors() + ")"
            );
        }
    }

    /** 위·경도가 캠퍼스 boundary 안인지 검증합니다. (분실·습득 공통) */
    public void validateOutdoorCoordinate(double latitude, double longitude) {
        if (!isInsideCampus(longitude, latitude)) {
            throw new IllegalArgumentException("위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.");
        }
    }

    private void loadBuildings() throws IOException {
        try (InputStream inputStream = new ClassPathResource(BUILDINGS_RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(inputStream);
            for (JsonNode buildingNode : root.get("buildings")) {
                String name = buildingNode.get("name").asText();
                int aboveGroundLevels = buildingNode.path("building:levels").asInt(1);
                int undergroundLevels = buildingNode.path("building:levels:underground").asInt(0);
                buildingsByName.put(name, new BuildingInfo(aboveGroundLevels, undergroundLevels));
            }
        }
    }

    private void loadCampusBoundary() throws IOException {
        try (InputStream inputStream = new ClassPathResource(BOUNDARY_RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(inputStream);
            JsonNode coordinates = root.get("features").get(0).get("geometry").get("coordinates").get(0);
            campusBoundaryRing = objectMapper.convertValue(
                    coordinates,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, double[].class)
            );
        }
    }

    private boolean isInsideCampus(double longitude, double latitude) {
        return isPointInPolygon(longitude, latitude, campusBoundaryRing);
    }

    private boolean isPointInPolygon(double x, double y, List<double[]> ring) {
        boolean inside = false;
        int size = ring.size();
        for (int i = 0, j = size - 1; i < size; j = i++) {
            double xi = ring.get(i)[0];
            double yi = ring.get(i)[1];
            double xj = ring.get(j)[0];
            double yj = ring.get(j)[1];

            boolean intersects = ((yi > y) != (yj > y))
                    && (x < (xj - xi) * (y - yi) / (yj - yi + 0.0d) + xi);
            if (intersects) {
                inside = !inside;
            }
        }
        return inside;
    }

    @Getter
    private static final class BuildingInfo {
        private final int aboveGroundLevels;
        private final int undergroundLevels;

        private BuildingInfo(int aboveGroundLevels, int undergroundLevels) {
            this.aboveGroundLevels = aboveGroundLevels;
            this.undergroundLevels = undergroundLevels;
        }

        private boolean isValidFloor(int floor) {
            if (floor == 0) {
                return false;
            }
            if (floor < 0) {
                return undergroundLevels > 0 && floor >= -undergroundLevels && floor <= -1;
            }
            return floor >= 1 && floor <= aboveGroundLevels;
        }

        private String describeAllowedFloors() {
            if (undergroundLevels > 0) {
                return "-" + undergroundLevels + "~-1, 1~" + aboveGroundLevels;
            }
            return "1~" + aboveGroundLevels;
        }
    }
}
