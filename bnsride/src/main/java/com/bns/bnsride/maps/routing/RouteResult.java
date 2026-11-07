package com.bns.bnsride.maps.routing;

import java.util.List;

/**
 * One road route: total distance and duration, the encoded polyline to draw, and per-leg values
 * (one leg per hop between waypoints). estimated is true when Google was not available.
 */
public record RouteResult(
        long distanceMeters,
        long durationSeconds,
        String encodedPolyline,
        List<Long> legDurationsSeconds,
        List<Long> legDistancesMeters,
        boolean estimated
) {
}
