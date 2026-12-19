package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;

/**
 * Synthetic road matrices for algorithm tests: points on a flat plane measured in kilometres,
 * driven at 60 km/h (one minute per kilometre). Lets tests reason about exact numbers without
 * calling Google.
 */
final class TestMatrices {

    private TestMatrices() {
    }

    static RouteMatrix plane(double[][] xy) {
        RouteMatrix m = new RouteMatrix(xy.length, false);
        for (int i = 0; i < xy.length; i++) {
            for (int j = 0; j < xy.length; j++) {
                double km = Math.hypot(xy[i][0] - xy[j][0], xy[i][1] - xy[j][1]);
                m.set(i, j, Math.round(km * 60), Math.round(km * 1000));
            }
        }
        return m;
    }

    static MatchingConfig config(double maxRouteOffsetMeters, long maxDetourMeters, double minScore,
                                 double greedyDetourWeight, boolean twoOpt, long dwellSeconds) {
        MatchingConfig d = MatchingConfig.defaults();
        return new MatchingConfig(d.maxCandidates(), maxRouteOffsetMeters, d.maxDetourSeconds(), d.maxTotalDetourSeconds(),
                maxDetourMeters, d.pickupToleranceSeconds(), d.maxFartherThanOriginSeconds(), minScore,
                d.weightDetourTime(), d.weightRouteOffset(), d.weightPickupTime(), d.weightDetourDistance(),
                d.weightDestination(), d.weightSeats(), greedyDetourWeight, twoOpt, dwellSeconds,
                d.samePlaceMeters(), d.maxStops());
    }
}
