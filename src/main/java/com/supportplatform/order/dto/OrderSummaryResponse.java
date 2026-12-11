package com.supportplatform.order.dto;

import com.supportplatform.order.OrderStatus;
import com.supportplatform.order.ServiceCode;

import java.time.Instant;
import java.util.UUID;

/** A row of the order queue. Field names are the frontend's contract (src/types/order.ts). */
public record OrderSummaryResponse(
        UUID id,
        String ref,
        UUID customerId,
        String customerName,
        String customerPhone,
        UUID conversationId,
        ServiceCode service,
        String option,
        boolean isMedical,
        long priceKobo,
        OrderStatus status,
        UUID assignedUserId,
        String assignedUserName,
        Instant createdAt,
        Instant updatedAt
) {
}
