package com.bns.bnsride.dto;

public record ChatMessageResponse(
        Long id,
        boolean mine,
        String text,
        String createdAt
) {
}