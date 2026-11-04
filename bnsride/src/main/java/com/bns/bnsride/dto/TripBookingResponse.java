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
        String meeting
) {
}
