package com.supportplatform.order;

import java.util.UUID;

/** The customer submitted the public form for an order; the bot follows up with payment details. */
public record FormSubmittedEvent(UUID tenantId, UUID orderId) {
}
