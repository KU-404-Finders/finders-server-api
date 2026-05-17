package com.finders.domain.campus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class CampusBuildingRegistry {

    private static final String BUILDINGS_RESOURCE = "campus/konkuk_buildings_full_coordinates.json";
    private static final String BOUNDARY_RESOURCE = "campus/konkuk_campus_boundary.json";

    private final ObjectMapper objectMapper = new ObjectMapper();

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
            JsonNode root = objectMapper.readTree(inputStream);
            for (JsonNode buildingNode : root.get("buildings")) {
                String id = buildingNode.get("id").asText();
                String name = buildingNode.get("name").asText();
                int aboveGroundLevels = buildingNode.path("building:levels").asInt(1);
                int undergroundLevels = buildingNode.path("building:levels:underground").asInt(0);
                List<double[]> ring = parseBoundaryRing(buildingNode.get("coordinate"));
                buildingsByName.put(
                        name,
                        new CampusBuilding(id, name, aboveGroundLevels, undergroundLevels, ring)
                );
            }
        }
    }

    private List<double[]> parseBoundaryRing(JsonNode coordinateNode) {
        JsonNode ringNode = coordinateNode.get(0);
        List<double[]> ring = new ArrayList<>(ringNode.size());
        for (JsonNode pointNode : ringNode) {
            double longitude = pointNode.get(0).asDouble();
            double latitude = pointNode.get(1).asDouble();
            ring.add(new double[]{longitude, latitude});
        }
        return ring;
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
}
