package com.bns.bnsride.maps.matching;

/**
 * Thresholds and weights for distance-based filtering, Greedy Ride Matching and Greedy Route
 * Optimization. All values come from application.properties (app.match.*); see MapsSettings.
 *
 * Weights do not need to add up to 1: the score divides by their sum, so only the ratios matter.
 */
public record MatchingConfig(
        int maxCandidates,
        double maxRouteOffsetMeters,
        long maxDetourSeconds,
        long maxTotalDetourSeconds,
        long maxDetourMeters,
        long pickupToleranceSeconds,
        long maxFartherThanOriginSeconds,
        double minScore,
        double weightDetourTime,
        double weightRouteOffset,
        double weightPickupTime,
        double weightDetourDistance,
        double weightDestination,
        double weightSeats,
        double greedyDetourWeight,
        boolean useTwoOpt,
        long dwellSeconds,
        double samePlaceMeters,
        int maxStops
) {

    public MatchingConfig {
        if (maxCandidates < 1) throw new IllegalArgumentException("app.match.max-candidates must be >= 1");
        if (maxRouteOffsetMeters <= 0 || maxDetourSeconds <= 0 || maxTotalDetourSeconds <= 0
                || maxDetourMeters <= 0 || pickupToleranceSeconds <= 0 || maxFartherThanOriginSeconds < 0) {
            throw new IllegalArgumentException("app.match thresholds must be positive");
        }
        if (minScore < 0 || minScore > 1) throw new IllegalArgumentException("app.match.min-score must be between 0 and 1");
        double[] w = {weightDetourTime, weightRouteOffset, weightPickupTime, weightDetourDistance, weightDestination, weightSeats};
        double sum = 0;
        for (double x : w) {
            if (!Double.isFinite(x) || x < 0) throw new IllegalArgumentException("app.match.weight.* must be >= 0");
            sum += x;
        }
        if (sum <= 0) throw new IllegalArgumentException("At least one app.match.weight.* must be > 0");
        if (greedyDetourWeight < 0 || greedyDetourWeight > 1) {
            throw new IllegalArgumentException("app.match.greedy-detour-weight must be between 0 and 1");
        }
        if (dwellSeconds < 0 || samePlaceMeters < 0 || maxStops < 1) {
            throw new IllegalArgumentException("Invalid app.match dwell/same-place/max-stops values");
        }
    }

    public double weightSum() {
        return weightDetourTime + weightRouteOffset + weightPickupTime + weightDetourDistance + weightDestination + weightSeats;
    }

    /** The defaults, identical to the values documented in application.properties.example. */
    public static MatchingConfig defaults() {
        return new MatchingConfig(12, 2000, 600, 1200, 8000, 900, 120, 0.15,
                0.35, 0.20, 0.20, 0.15, 0.10, 0.05,
                0.5, true, 60, 300, 20);
    }
}
