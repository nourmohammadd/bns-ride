package com.bns.bnsride.maps.matching;

import java.time.LocalDateTime;
import java.util.List;

/**
 * An ordered route: start, the stops in visiting order, then the trip destination.
 *
 * @param durationSeconds        start to arrival at the destination, including stop dwell time and waiting
 * @param greedyDurationSeconds  the duration of the greedy order before 2-opt (equal to durationSeconds if 2-opt found nothing)
 * @param twoOptMoves            how many 2-opt segment reversals were accepted
 * @param problem                why the route is not feasible (null when feasible)
 */
public record RoutePlan(
        List<RouteStop> stops,
        List<LocalDateTime> arrivals,
        LocalDateTime endArrival,
        long durationSeconds,
        long distanceMeters,
        long waitSeconds,
        boolean feasible,
        String problem,
        long greedyDurationSeconds,
        int twoOptMoves
) {

    public LocalDateTime arrivalOf(String stopId) {
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).id().equals(stopId)) return arrivals.get(i);
        }
        return null;
    }

    public int positionOf(String stopId) {
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).id().equals(stopId)) return i;
        }
        return -1;
    }

    /** Seconds saved by 2-opt compared with the plain greedy order. */
    public long twoOptImprovementSeconds() {
        return Math.max(0, greedyDurationSeconds - durationSeconds);
    }
}
