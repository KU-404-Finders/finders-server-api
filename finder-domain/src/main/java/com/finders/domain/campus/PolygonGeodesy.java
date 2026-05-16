package com.finders.domain.campus;

import java.util.List;

/**
 * 캠퍼스 폴리곤(경도·위도) 기준 거리·포함 판정.
 * 좌표 순서: ring의 각 점은 [longitude, latitude].
 */
public final class PolygonGeodesy {

    private static final double METERS_PER_DEGREE_LAT = 111_320.0;

    private PolygonGeodesy() {
    }

    public static boolean isPointInPolygon(double latitude, double longitude, List<double[]> ring) {
        double x = longitude;
        double y = latitude;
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

    /**
     * 점에서 폴리곤 경계(모든 변)까지의 최단 거리(미터).
     * 폴리곤 내부이면 0.
     */
    public static double distanceToPolygonBoundaryMeters(double latitude, double longitude, List<double[]> ring) {
        if (ring == null || ring.size() < 3) {
            throw new IllegalArgumentException("폴리곤 ring은 최소 3개 점이 필요합니다.");
        }
        if (isPointInPolygon(latitude, longitude, ring)) {
            return 0.0;
        }

        double minDistance = Double.MAX_VALUE;
        int size = ring.size();
        for (int i = 0; i < size; i++) {
            double[] start = ring.get(i);
            double[] end = ring.get((i + 1) % size);
            double segmentDistance = distancePointToSegmentMeters(
                    latitude,
                    longitude,
                    start[1],
                    start[0],
                    end[1],
                    end[0]
            );
            minDistance = Math.min(minDistance, segmentDistance);
        }
        return minDistance;
    }

    /**
     * 점에서 선분까지의 최단 거리(미터). 쿼리 위도 기준 등거방 위도 투영.
     */
    public static double distancePointToSegmentMeters(
            double latitude,
            double longitude,
            double lat1,
            double lon1,
            double lat2,
            double lon2
    ) {
        double ax = toEastMeters(lon1, longitude, latitude);
        double ay = toNorthMeters(lat1, latitude);
        double bx = toEastMeters(lon2, longitude, latitude);
        double by = toNorthMeters(lat2, latitude);

        double abx = bx - ax;
        double aby = by - ay;
        double abLenSq = abx * abx + aby * aby;
        double t = abLenSq == 0.0 ? 0.0 : -(ax * abx + ay * aby) / abLenSq;
        t = Math.max(0.0, Math.min(1.0, t));

        double closestX = ax + t * abx;
        double closestY = ay + t * aby;
        return Math.hypot(closestX, closestY);
    }

    private static double toNorthMeters(double targetLat, double refLat) {
        return (targetLat - refLat) * METERS_PER_DEGREE_LAT;
    }

    private static double toEastMeters(double targetLon, double refLon, double refLat) {
        return (targetLon - refLon) * METERS_PER_DEGREE_LAT * Math.cos(Math.toRadians(refLat));
    }
}
