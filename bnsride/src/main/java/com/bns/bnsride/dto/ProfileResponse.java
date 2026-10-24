package com.bns.bnsride.dto;

public record ProfileResponse(
        Long id,
        String fullName,
        String universityEmail,
        String phone,
        String gender,
        String role,
        String universityName,
        boolean verified,
        boolean hasPhoto,
        long photoVersion,
        String memberSince,
        int count,
        Double ratingAverage,
        int ratingCount
) {
}