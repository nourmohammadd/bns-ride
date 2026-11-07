package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Input for one matching run on one trip.
 *
 * @param startIndex     RouteMatrix index of where the driver starts (live GPS or planned origin)
 * @param endIndex       RouteMatrix index of the trip destination
 * @param startTime      when the driver leaves startIndex (departure time, or now for trips already moving)
 * @param seatsAvailable free seats left on the trip (accepted passengers already removed)
 * @param committed      passengers already accepted: always kept in the route
 * @param candidates     pending requests to choose from
 */
public record MatchProblem(
        RouteMatrix matrix,
        int startIndex,
        int endIndex,
        LocalDateTime startTime,
        int seatsAvailable,
        int totalSeats,
        List<MatchCandidate> committed,
        List<MatchCandidate> candidates
) {
}
