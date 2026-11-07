package com.bns.bnsride.maps.matching;

import java.time.LocalDateTime;

/**
 * A place the driver has to stop at: a passenger pickup or a passenger drop-off.
 *
 * @param id          unique stop id (for example "booking-12:P")
 * @param ownerId     the passenger request this stop belongs to
 * @param pointIndex  index of the stop's location in the RouteMatrix
 * @param earliest    do not arrive before this time (null = no limit); arriving early means waiting
 * @param latest      must arrive by this time (null = no limit)
 * @param mustFollowId a stop that has to be visited first (a drop-off follows its pickup), or null
 */
public record RouteStop(
        String id,
        String ownerId,
        String label,
        Kind kind,
        int pointIndex,
        LocalDateTime earliest,
        LocalDateTime latest,
        String mustFollowId
) {
    public enum Kind { PICKUP, DROPOFF }
}
