package com.finders.domain.campus;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PolygonGeodesyTest {

    @Test
    void pointInsidePolygon_hasZeroBoundaryDistance() {
        List<double[]> square = List.of(
                new double[]{0.0, 0.0},
                new double[]{0.0, 1.0},
                new double[]{1.0, 1.0},
                new double[]{1.0, 0.0},
                new double[]{0.0, 0.0}
        );

        double distance = PolygonGeodesy.distanceToPolygonBoundaryMeters(0.5, 0.5, square);
        assertThat(distance).isZero();
    }

    @Test
    void pointOutsidePolygon_hasPositiveBoundaryDistance() {
        List<double[]> square = List.of(
                new double[]{0.0, 0.0},
                new double[]{0.0, 1.0},
                new double[]{1.0, 1.0},
                new double[]{1.0, 0.0},
                new double[]{0.0, 0.0}
        );

        double distance = PolygonGeodesy.distanceToPolygonBoundaryMeters(2.0, 0.5, square);
        assertThat(distance).isGreaterThan(0.0);
    }
}
