package com.bns.bnsride.dto;

/**
 * Optional body of a seat request (added for Google Maps).
 * TO_UNIVERSITY trips: the passenger's pickup point. FROM_UNIVERSITY trips: the passenger's drop-off point.
 * requestedPickupTime looks like 2026-10-20T08:00 (same format as departureTime).
 */
public record BookingLocationRequest(
        Double pickupLatitude,
        Double pickupLongitude,
        String pickupLabel,
        Double dropoffLatitude,
        Double dropoffLongitude,
        String dropoffLabel,
        String requestedPickupTime
) {
}
