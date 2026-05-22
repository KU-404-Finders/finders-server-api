package com.finders.domain.campus;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class CampusBuildingRegistry {

    private static final String BUILDINGS_RESOURCE = "campus/konkuk_buildings_full_coordinates.json";
    private static final String BOUNDARY_RESOURCE = "campus/konkuk_campus_boundary.json";

    private final JsonMapper jsonMapper;

    private final Map<String, CampusBuilding> buildingsByName = new LinkedHashMap<>();
    private List<double[]> campusBoundaryRing = List.of();

    @PostConstruct
    void init() throws IOException {
        loadCampusData();
    }

    public void loadCampusData() throws IOException {
        buildingsByName.clear();
        loadBuildings();
        loadCampusBoundary();
    }

    public boolean existsByName(String buildingName) {
        return buildingsByName.containsKey(buildingName);
    }

    public Optional<CampusBuilding> findByName(String buildingName) {
        return Optional.ofNullable(buildingsByName.get(buildingName));
    }

    public CampusBuilding requireByName(String buildingName) {
        CampusBuilding building = buildingsByName.get(buildingName);
        if (building == null) {
            throw new IllegalArgumentException("등록되지 않은 건물명입니다: " + buildingName);
        }
        return building;
    }

    public Collection<CampusBuilding> getAllBuildings() {
        return Collections.unmodifiableCollection(buildingsByName.values());
    }

    public List<double[]> getCampusBoundaryRing() {
        return Collections.unmodifiableList(campusBoundaryRing);
    }

    public boolean isInsideCampus(double latitude, double longitude) {
        return PolygonGeodesy.isPointInPolygon(latitude, longitude, campusBoundaryRing);
    }

    private void loadBuildings() throws IOException {
        try (InputStream inputStream = new ClassPathResource(BUILDINGS_RESOURCE).getInputStream()) {
            JsonNode root = jsonMapper.readTree(inputStream);
            JsonNode buildingsNode = requireArray(root, "buildings");
            Set<Integer> buildingIds = new HashSet<>();
            for (JsonNode buildingNode : buildingsNode) {
                int id = requireInt(buildingNode, "id");
                if (!buildingIds.add(id)) {
                    throw new IllegalStateException("중복된 건물 id입니다: " + id);
                }
                String name = requireText(buildingNode, "name");
                int aboveGroundLevels = buildingNode.path("building:levels").asInt(1);
                int undergroundLevels = buildingNode.path("building:levels:underground").asInt(0);
                List<double[]> ring = parseBoundaryRing(requireArray(buildingNode, "coordinate"));
                CampusBuilding previous = buildingsByName.put(
                        name,
                        new CampusBuilding(id, name, aboveGroundLevels, undergroundLevels, ring));
                if (previous != null) {
                    throw new IllegalStateException("중복된 건물명입니다: " + name);
                }
            }
        }
    }

    private List<double[]> parseBoundaryRing(JsonNode coordinateNode) {
        if (coordinateNode.isEmpty() || !coordinateNode.get(0).isArray()) {
            throw new IllegalStateException("건물 coordinate는 하나 이상의 ring 배열을 포함해야 합니다.");
        }
        JsonNode ringNode = coordinateNode.get(0);
        List<double[]> ring = new ArrayList<>(ringNode.size());
        for (JsonNode pointNode : ringNode) {
            if (!pointNode.isArray() || pointNode.size() < 2) {
                throw new IllegalStateException("건물 coordinate의 각 점은 [longitude, latitude] 배열이어야 합니다.");
            }
            double longitude = pointNode.get(0).asDouble();
            double latitude = pointNode.get(1).asDouble();
            ring.add(new double[]{longitude, latitude});
        }
        return ring;
    }

    private void loadCampusBoundary() throws IOException {
        try (InputStream inputStream = new ClassPathResource(BOUNDARY_RESOURCE).getInputStream()) {
            JsonNode root = jsonMapper.readTree(inputStream);
            JsonNode coordinates = root.get("features").get(0).get("geometry").get("coordinates").get(0);
            campusBoundaryRing = jsonMapper.convertValue(
                    coordinates,
                    jsonMapper.getTypeFactory().constructCollectionType(List.class, double[].class)
            );
        }
    }

    private JsonNode requireArray(JsonNode parent, String fieldName) {
        JsonNode node = parent.get(fieldName);
        if (node == null || !node.isArray()) {
            throw new IllegalStateException("필수 배열 필드가 없거나 배열이 아닙니다: " + fieldName);
        }
        return node;
    }

    private int requireInt(JsonNode parent, String fieldName) {
        JsonNode node = parent.get(fieldName);
        if (node == null || !node.canConvertToInt()) {
            throw new IllegalStateException("필수 정수 필드가 없거나 정수가 아닙니다: " + fieldName);
        }
        return node.asInt();
    }

    private String requireText(JsonNode parent, String fieldName) {
        JsonNode node = parent.get(fieldName);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new IllegalStateException("필수 문자열 필드가 없거나 비어 있습니다: " + fieldName);
        }
        return node.asText();
    }
}
