package com.supportplatform.order;

import java.util.UUID;

/** A customer sent a payment screenshot that staff now have to check. */
public record PaymentReceivedEvent(UUID tenantId, UUID orderId) {
}
