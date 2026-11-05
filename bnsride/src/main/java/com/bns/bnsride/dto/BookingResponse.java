package com.bns.bnsride.dto;

public record BookingResponse(
        Long id,
        String status,
        String createdAt,
        String meeting,
        TripResponse trip
) {
}
