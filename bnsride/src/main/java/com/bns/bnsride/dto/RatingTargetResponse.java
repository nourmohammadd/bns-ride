package com.bns.bnsride.dto;

public record RatingTargetResponse(
        Long userId,
        String name,
        String role,
        boolean rated,
        Integer score
) {
}