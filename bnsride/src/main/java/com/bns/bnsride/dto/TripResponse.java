package com.bns.bnsride.dto;

public record TripResponse(
        Long id,
        String fromLocation,
        String toLocation,
        String departureTime,
        int totalSeats,
        int availableSeats,
        boolean femaleOnly,
        String status,
        String driverName,
        Long universityId,
        String universityName,
        String direction,
        Long driverId,
        Double driverRating,
        int driverRatingCount
) {
}