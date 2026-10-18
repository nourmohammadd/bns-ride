package com.bns.bnsride.dto;

public record NotificationResponse(
        Long id,
        String type,
        String title,
        String body,
        Long tripId,
        boolean read,
        String createdAt
) {
}