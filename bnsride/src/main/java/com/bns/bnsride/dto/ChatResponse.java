package com.bns.bnsride.dto;

import java.util.List;

public record ChatResponse(
        boolean open,
        String closedReason,
        String partnerName,
        Long partnerId,
        List<ChatMessageResponse> messages
) {
}