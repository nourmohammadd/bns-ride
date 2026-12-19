package com.bns.bnsride.maps.matching;

import java.time.LocalDateTime;

/**
 * One passenger request as the matcher sees it.
 *
 * @param pickupIndex       RouteMatrix index of the pickup point, or null when the passenger boards at the trip start
 * @param dropoffIndex      RouteMatrix index of the drop-off point, or null when the passenger rides to the trip destination
 * @param requestedPickupTime when the passenger wants to be picked up (null = any time on this trip)
 * @param routeOffsetMeters straight-line distance from the passenger's point(s) to the driver's planned route (pre-filter value)
 * @param requestedAt       when the request was sent (used only to break exact score ties fairly)
 */
public record MatchCandidate(
        String id,
        String label,
        Integer pickupIndex,
        Integer dropoffIndex,
        LocalDateTime requestedPickupTime,
        double routeOffsetMeters,
        LocalDateTime requestedAt
) {
}
