package com.finders.domain.campus;

import lombok.Getter;

import java.util.List;

@Getter
public class CampusBuilding {

    private final String id;
    private final String name;
    private final int aboveGroundLevels;
    private final int undergroundLevels;
    private final List<double[]> boundaryRing;

    public CampusBuilding(
            String id,
            String name,
            int aboveGroundLevels,
            int undergroundLevels,
            List<double[]> boundaryRing
    ) {
        this.id = id;
        this.name = name;
        this.aboveGroundLevels = aboveGroundLevels;
        this.undergroundLevels = undergroundLevels;
        this.boundaryRing = List.copyOf(boundaryRing);
    }

    public boolean isValidFloor(int floor) {
        if (floor == 0) {
            return false;
        }
        if (floor < 0) {
            return undergroundLevels > 0 && floor >= -undergroundLevels && floor <= -1;
        }
        return floor >= 1 && floor <= aboveGroundLevels;
    }

    public String describeAllowedFloors() {
        if (undergroundLevels > 0) {
            return "-" + undergroundLevels + "~-1, 1~" + aboveGroundLevels;
        }
        return "1~" + aboveGroundLevels;
    }

    public double distanceToBoundaryMeters(double latitude, double longitude) {
        return PolygonGeodesy.distanceToPolygonBoundaryMeters(latitude, longitude, boundaryRing);
    }
}
