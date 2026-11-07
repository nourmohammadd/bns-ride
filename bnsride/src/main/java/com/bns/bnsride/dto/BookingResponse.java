package com.bns.bnsride.dto;

public record BookingResponse(
        Long id,
        String status,
        String createdAt,
        String meeting,
        TripResponse trip,
        // added for Google Maps (the passenger's own pickup / drop-off)
        Double pickupLatitude,
        Double pickupLongitude,
        String pickupLabel,
        Double dropoffLatitude,
        Double dropoffLongitude,
        String dropoffLabel,
        String requestedPickupTime
) {
}
