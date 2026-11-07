package com.bns.bnsride.maps.matching;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Output of GreedyRideMatcher.
 *
 * @param selected      chosen requests in the order the greedy loop picked them
 * @param rejected      every other request, with the reasons it was not chosen
 * @param plan          the proposed route with committed + selected passengers (pickup order from GreedyRouteOptimizer)
 * @param baseline      the route with only the already-accepted passengers
 * @param seatsLeft     free seats left if the driver accepts every selected request
 */
public record MatchResult(
        List<Selection> selected,
        List<Rejection> rejected,
        RoutePlan plan,
        RoutePlan baseline,
        long directDurationSeconds,
        long directDistanceMeters,
        int seatsLeft,
        boolean estimated
) {

    public record Selection(
            String id,
            String label,
            int round,
            double score,
            Map<String, Double> factors,
            long addedSeconds,
            long addedMeters,
            LocalDateTime pickupEta,
            LocalDateTime dropoffEta,
            String explanation
    ) {
    }

    public record Rejection(
            String id,
            String label,
            List<String> reasons
    ) {
    }
}
