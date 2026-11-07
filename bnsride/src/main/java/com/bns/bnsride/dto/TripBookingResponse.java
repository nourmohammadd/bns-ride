package com.bns.bnsride.dto;

public record TripBookingResponse(
        Long id,
        String status,
        String passengerName,
        String createdAt,
        String attendance,
        Long passengerId,
        Double passengerRating,
        int passengerRatingCount,
        int passengerNoShows,
        String meeting,
        // added for Google Maps (where the driver should pick up / drop off this passenger)
        Double pickupLatitude,
        Double pickupLongitude,
        String pickupLabel,
        Double dropoffLatitude,
        Double dropoffLongitude,
        String dropoffLabel,
        String requestedPickupTime
) {
}
