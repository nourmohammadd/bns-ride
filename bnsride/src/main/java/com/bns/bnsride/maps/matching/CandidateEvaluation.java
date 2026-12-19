package com.bns.bnsride.maps.matching;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * The result of checking one candidate against the current route.
 *
 * @param reasons          why the candidate is not suitable (empty when feasible)
 * @param factors          normalised score factors in [0,1] (only when feasible)
 * @param addedSeconds     extra time this passenger adds to the trip (road time + stop dwell + waiting)
 * @param addedMeters      extra road distance this passenger adds
 * @param pickupEta        estimated pickup time (the trip start time when boarding at the start)
 * @param dropoffEta       estimated drop-off time (the destination arrival when riding to the end)
 * @param sharedRouteRatio share of the driver's direct route that the passenger rides along (destination compatibility)
 */
public record CandidateEvaluation(
        MatchCandidate candidate,
        boolean feasible,
        List<String> reasons,
        double score,
        Map<String, Double> factors,
        RoutePlan plan,
        List<RouteStop> stops,
        long addedSeconds,
        long addedMeters,
        LocalDateTime pickupEta,
        LocalDateTime dropoffEta,
        double sharedRouteRatio
) {
}
